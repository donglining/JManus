package com.br.aurora.service;

import com.br.config.CybertronConfig;
import com.br.tool.cybertron.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 赛博坦知识库查询服务
 * 封装与赛博坦知识库的交互，提供问答功能
 */
@Slf4j
@Service
public class CybertronService {
    
    @Autowired
    private ConnectionPool connectionPool;
    
    @Autowired
    private CybertronConfig cybertronConfig;
    
    /**
     * 查询赛博坦知识库
     * @param question 用户问题
     * @param username 用户名（用于日志和追踪）
     * @return 赛博坦的回答
     */
    public String query(String question, String username) {
        log.info("🔍 开始查询赛博坦知识库，系统用户: {}, 问题: {}", username, question);
        
        try (CybertronConnection connection = connectionPool.getConnection()) {
            // 创建 CompletableFuture 等待异步响应
            final CompletableFuture<AnswerData> responseFuture = new CompletableFuture<>();
            
            // 构建请求消息
            RequestMessage requestMessage = new RequestMessage();
            requestMessage.setQuestion(question);
            // 赛博坦知识库使用固定的用户名，与本系统用户无关
            requestMessage.setUsername("yudong.zhao@brgroup.com");
            requestMessage.setCybertron_robot_key(cybertronConfig.getRobotKey());
            requestMessage.setCybertron_robot_token(cybertronConfig.getRobotToken());
            requestMessage.setSegment_code(cybertronConfig.getSegmentCode());
            
            // 发送消息并注册回调
            connection.sendMessage(requestMessage, new StreamCallback() {
                private final CompletableFuture<AnswerData> future = responseFuture;
                
                @Override
                public void onMessage(WebSocketResponse message) {
//                    log.info("📨 收到赛博坦消息: type={}, content={}",
//                        message != null ? message.getClass().getSimpleName() : "null",
//                        message);
                }
                
                @Override
                public void onError(Throwable throwable) {
                    log.error("❌ 赛博坦查询出错", throwable);
                    if (future != null && !future.isDone()) {
                        future.completeExceptionally(throwable);
                    }
                }
                
                @Override
                public void onClose(int code, String reason) {
                    log.warn("⚠️ WebSocket 连接关闭: code={}, reason={}", code, reason);
                    if (future != null && !future.isDone()) {
                        future.completeExceptionally(
                            new RuntimeException("WebSocket连接关闭: " + reason)
                        );
                    }
                }
                
                @Override
                public void onFinish(AnswerData answerData) {
                    log.info("✅ 赛博坦查询完成，收到答案: {}", 
                        answerData != null && answerData.getAnswer() != null 
                            ? answerData.getAnswer().substring(0, Math.min(100, answerData.getAnswer().length())) + "..." 
                            : "null");
                    if (future != null && !future.isDone()) {
                        future.complete(answerData);
                    }
                }
            });
            
            // 等待响应完成（带超时）
            int timeout = cybertronConfig.getTimeoutSeconds();
            AnswerData answerData = responseFuture.get(timeout, TimeUnit.SECONDS);
            
            String answer = answerData.getAnswer();
            log.info("📝 赛博坦回答长度: {}", answer != null ? answer.length() : 0);
            
            return answer;
            
        } catch (TimeoutException e) {
            String errorMsg = "赛博坦查询超时: " + e.getMessage();
            log.error("⏱️ {}", errorMsg);
            throw new RuntimeException(errorMsg, e);
            
        } catch (ExecutionException e) {
            String errorMsg = "赛博坦查询执行异常: " + e.getCause().getMessage();
            log.error("❌ {}", errorMsg, e.getCause());
            throw new RuntimeException(errorMsg, e.getCause());
            
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            String errorMsg = "赛博坦查询线程被中断: " + e.getMessage();
            log.error("⚠️ {}", errorMsg);
            throw new RuntimeException(errorMsg, e);
            
        } catch (Exception e) {
            String errorMsg = "赛博坦查询异常: " + e.getMessage();
            log.error("❌ {}", errorMsg, e);
            throw new RuntimeException(errorMsg, e);
        }
    }
    
    /**
     * 查询赛博坦知识库（使用默认用户名）
     * @param question 用户问题
     * @return 赛博坦的回答
     */
    public String query(String question) {
        return query(question, "system-user");
    }
    
    /**
     * 判断赛博坦的回答是否来自知识库检索
     * 如果答案中包含"知识来源"标记，说明是从知识库中检索到的内容
     * 否则只是大模型的通用回答，不算真正的知识库答案
     * 
     * @param answer 赛博坦的回答
     * @return true 表示是真正的知识库答案，false 表示只是通用回答
     */
    public boolean isValidKnowledgeAnswer(String answer) {
        if (answer == null || answer.trim().isEmpty()) {
            return false;
        }
        
        // 检查是否包含知识来源标记
        // 可能的标记格式：知识来源、知识来源：、来源：等
        return answer.contains("知识来源") || 
               answer.contains("知识库来源") ||
               answer.contains("参考来源") ||
               answer.contains("来源：") ||
               answer.contains("引用来源");
    }
}


package com.br.aurora.service;

import com.alibaba.cloud.ai.manus.llm.LlmService;
import com.alibaba.cloud.ai.manus.prompt.model.enums.PromptEnum;
import com.alibaba.cloud.ai.manus.prompt.service.PromptService;
import com.br.aurora.config.CybertronConfig;
import com.br.tool.cybertron.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;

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
    
    @Autowired
    private LlmService llmService;
    
    @Autowired
    private PromptService promptService;
    
    /**
     * 全局递增计数器，用于生成唯一ID
     */
    private static final AtomicLong SEQUENCE = new AtomicLong(0);
    
    /**
     * 最大序列号（4位数字）
     */
    private static final long MAX_SEQUENCE = 9999L;
    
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
            requestMessage.setSegment_code(generate12DigitId());
            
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
                            ? answerData.getAnswer()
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
     * 判断赛博坦的回答是否真正回答了用户的问题
     * 
     * @param userQuestion 用户的问题
     * @param answer 赛博坦的回答
     * @return true 表示有效回答，false 表示未回答或无关回答
     */
    public boolean isValidKnowledgeAnswer(String userQuestion, String answer) {
        if (answer == null || answer.trim().isEmpty()) {
            return false;
        }
        
        // 1. 检查是否包含知识来源标记
        boolean hasSourceMarker = answer.contains("知识来源") || 
                                 answer.contains("知识库目录") ||
                                 answer.contains("目录序号")||
                answer.contains("《")||
                answer.contains("来源于");

        if (hasSourceMarker) {
            log.info("✅ 包含知识来源标记，进一步判断是否回答了问题");
            return true;
        }
        
//        // 2. 使用大模型判断是否真正回答了用户的问题
//        boolean answeredQuestion = isQuestionAnswered(userQuestion, answer);
//
//        if (hasSourceMarker && answeredQuestion) {
//            log.info("✅ 包含知识来源且回答了用户问题，判定为有效答案");
//            return true;
//        }
//
//        if (!hasSourceMarker && answeredQuestion) {
//            log.info("⚠️ 未包含知识来源标记，但回答了用户问题，判定为有效答案");
//            return true;
//        }
        
        log.info("❌ 未回答用户问题或无知识来源，判定为无效答案");
        return false;
    }
    
    /**
     * 使用大模型判断回答是否真正回答了用户的问题
     * 
     * @param userQuestion 用户的问题
     * @param answer 赛博坦的回答
     * @return true 表示回答了问题，false 表示未回答
     */
    private boolean isQuestionAnswered(String userQuestion, String answer) {
        try {
            log.info("🤖 调用大模型判断回答是否有效...");
            
            // 构建变量 Map，用于替换提示词中的占位符
            Map<String, Object> variables = new HashMap<>();
            variables.put("userQuestion", userQuestion);
            variables.put("answerContent", answer);
            
            // 使用 PromptService 渲染提示词
            String systemPrompt = promptService.renderPrompt(
                PromptEnum.PLANNING_ANSWER_QUALITY_CHECK.getPromptName(),
                variables
            );
            
            String userPrompt = "用户问题：" + userQuestion + "\n\n" +
                               "回答内容：" + answer + "\n\n" +
                               "这个回答是否真正回答了用户的问题？";
            
            // 调用大模型（与 ChatService 保持一致的调用方式）
            ChatClient chatClient = llmService.getDiaChatClient();
            String result = chatClient.prompt()
                    .system(systemPrompt)
                    .user(userPrompt)
                    .call()
                    .content();
            
            boolean answered = result != null && result.trim().toUpperCase().contains("YES");
            log.info("🎯 大模型判断结果: {} -> {}", userQuestion, answered ? "已回答" : "未回答");
            
            return answered;
            
        } catch (Exception e) {
            log.error("❌ 大模型判断失败", e);
            // 失败时保守判断：如果回答长度>100字符，认为可能有效
            return answer.length() > 100;
        }
    }
    
    /**
     * 生成12位唯一数字ID
     * 格式：8位时间戳（秒级） + 4位递增序列号
     * 
     * 示例：
     * - 172959518401 (8位时间 + 4位序列)
     * - 172959518402
     * - 172959518403
     * 
     * 特性：
     * - 固定12位数字
     * - 单调递增（同一秒内按序列递增）
     * - 线程安全
     * - 支持高并发（每秒最多9999个ID）
     * 
     * @return 12位数字ID字符串
     */
    public static String generate12DigitId() {
        // 获取当前时间戳（秒级）
        long currentTimeSeconds = System.currentTimeMillis() / 1000;
        
        // 取最后8位作为时间部分
        long timePart = currentTimeSeconds % 100000000L;
        
        // 获取递增序列号（0-9999循环）
        long sequence = SEQUENCE.getAndIncrement() % (MAX_SEQUENCE + 1);
        
        // 拼接：8位时间 + 4位序列号
        String id = String.format("%08d%04d", timePart, sequence);
        
        return id;
    }
}


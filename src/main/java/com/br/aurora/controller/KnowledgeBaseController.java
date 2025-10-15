package com.br.aurora.controller;

import com.br.aurora.service.CybertronService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

/**
 * 知识库查询控制器
 * 提供赛博坦知识库查询接口
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/knowledge")
public class KnowledgeBaseController {
    
    @Autowired
    private CybertronService cybertronService;
    
    /**
     * 查询赛博坦知识库
     * @param question 用户问题
     * @param username 用户名（可选）
     * @return 知识库回答
     */
    @PostMapping("/query")
    @CrossOrigin(origins = "*")
    public ResponseEntity<Map<String, Object>> queryKnowledgeBase(
            @RequestParam String question,
            @RequestParam(required = false, defaultValue = "default-user") String username) {
        
        try {
            log.info("📚 收到知识库查询请求，用户: {}, 问题: {}", username, question);
            
            // 调用赛博坦查询服务
            String answer = cybertronService.query(question, username);
            
            // 构建响应
            Map<String, Object> response = new HashMap<>();
            response.put("status", "success");
            response.put("question", question);
            response.put("answer", answer);
            response.put("source", "cybertron");
            
            log.info("✅ 知识库查询成功，回答长度: {}", answer != null ? answer.length() : 0);
            return ResponseEntity.ok(response);
            
        } catch (Exception e) {
            log.error("❌ 知识库查询失败", e);
            
            Map<String, Object> errorResponse = new HashMap<>();
            errorResponse.put("status", "error");
            errorResponse.put("message", "知识库查询失败: " + e.getMessage());
            errorResponse.put("question", question);
            
            return ResponseEntity.internalServerError().body(errorResponse);
        }
    }
    
    /**
     * 测试接口 - 验证知识库连接
     */
    @GetMapping("/ping")
    @CrossOrigin(origins = "*")
    public ResponseEntity<Map<String, Object>> ping() {
        try {
            String testAnswer = cybertronService.query("你好", "ping-test");
            
            Map<String, Object> response = new HashMap<>();
            response.put("status", "success");
            response.put("message", "知识库连接正常");
            response.put("testResponse", testAnswer);
            
            return ResponseEntity.ok(response);
            
        } catch (Exception e) {
            log.error("❌ 知识库连接测试失败", e);
            
            Map<String, Object> errorResponse = new HashMap<>();
            errorResponse.put("status", "error");
            errorResponse.put("message", "知识库连接失败: " + e.getMessage());
            
            return ResponseEntity.internalServerError().body(errorResponse);
        }
    }
}


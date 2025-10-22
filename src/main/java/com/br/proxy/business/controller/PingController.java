package com.br.proxy.business.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "ping")
@RestController
public class PingController {
    /**
     * K8s心跳访问接口
     */
    @GetMapping(value = "/ping")
    public String ping() {
        return "pong-" + System.currentTimeMillis();
    }

}
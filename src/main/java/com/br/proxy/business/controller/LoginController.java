package com.br.proxy.business.controller;

import com.alibaba.cloud.ai.manus.coordinator.service.Result;
import com.br.aurora.context.UserContext;
import com.br.proxy.business.service.LoginService;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;


@Slf4j
@RestController
@RequestMapping("/api/v1/user")
public class LoginController {

    @Resource
    private LoginService loginService;

    @PostMapping("/login")
    public Result<UserContext>  login(@RequestParam String code, HttpServletResponse response) {
        UserContext userContext = loginService.login(code, response);
        return Result.success(userContext);
    }

    @GetMapping("/logout")
    public void logout(HttpServletRequest request, HttpServletResponse response) {
        loginService.logout(request, response);
    }


}

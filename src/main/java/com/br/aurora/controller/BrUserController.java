package com.br.aurora.controller;

import com.br.aurora.context.UserContext;
import com.br.aurora.service.BrUserService;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;


@Slf4j
@RestController
@RequestMapping("/api/v1/user")
public class BrUserController {

    @Resource
    private BrUserService brUserService;

    @PostMapping("/login")
    public UserContext login(@RequestParam String code, HttpServletResponse response) {
        UserContext userContext = brUserService.login(code, response);
        return userContext;
    }

    @GetMapping("/logout")
    public void logout(HttpServletRequest request, HttpServletResponse response) {
        brUserService.logout(request, response);
    }


}

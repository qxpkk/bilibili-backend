package com.bilibili.backend.controller;

import com.bilibili.backend.common.Result;
import com.bilibili.backend.dto.Dtos;
import com.bilibili.backend.service.AuthService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 认证接口：POST /api/auth/login、POST /api/auth/register */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    /** 登录：账号 + 密码，成功返回 token 与用户资料 */
    @PostMapping("/login")
    public Result<Dtos.AuthResult> login(@RequestBody Dtos.LoginRequest request) {
        return Result.ok(authService.login(request));
    }

    /** 注册：成功后直接返回 token，前端自动登录 */
    @PostMapping("/register")
    public Result<Dtos.AuthResult> register(@RequestBody Dtos.RegisterRequest request) {
        return Result.ok(authService.register(request));
    }
}

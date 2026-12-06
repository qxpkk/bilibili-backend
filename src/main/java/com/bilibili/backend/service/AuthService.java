package com.bilibili.backend.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.bilibili.backend.common.BusinessException;
import com.bilibili.backend.dto.Dtos;
import com.bilibili.backend.entity.UserEntity;
import com.bilibili.backend.mapper.UserMapper;
import com.bilibili.backend.security.JwtUtil;
import com.bilibili.backend.util.PasswordUtil;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/** 认证：登录、注册。 */
@Service
public class AuthService {

    private final UserMapper userMapper;
    private final UserService userService;
    private final JwtUtil jwtUtil;

    public AuthService(UserMapper userMapper, UserService userService, JwtUtil jwtUtil) {
        this.userMapper = userMapper;
        this.userService = userService;
        this.jwtUtil = jwtUtil;
    }

    /** 账号密码登录，成功后签发 JWT 并返回用户资料 */
    public Dtos.AuthResult login(Dtos.LoginRequest request) {
        if (request.account() == null || request.account().isBlank()
                || request.password() == null || request.password().isBlank()) {
            throw new BusinessException(422, "账号和密码不能为空");
        }
        UserEntity user = userMapper.selectOne(Wrappers.<UserEntity>lambdaQuery()
                .eq(UserEntity::getUsername, request.account())
                .or()
                .eq(UserEntity::getPhone, request.account()));
        if (user == null || !PasswordUtil.matches(request.password(), user.getPasswordHash())) {
            throw new BusinessException(1001, "账号或密码错误");
        }
        String token = jwtUtil.createToken(user.getUserId());
        return new Dtos.AuthResult(token, userService.getProfile(user.getUserId()));
    }

    /** 注册新用户并直接签发登录 token */
    public Dtos.AuthResult register(Dtos.RegisterRequest request) {
        if (request.name() == null || request.name().isBlank()
                || request.phone() == null || request.phone().isBlank()
                || request.password() == null || request.password().length() < 6) {
            throw new BusinessException(422, "昵称/手机号不能为空，密码至少 6 位");
        }
        boolean nameExists = userMapper.selectCount(Wrappers.<UserEntity>lambdaQuery()
                .eq(UserEntity::getUsername, request.name())) > 0;
        if (nameExists) {
            throw new BusinessException(409, "该昵称已被注册，请更换");
        }
        boolean phoneExists = userMapper.selectCount(Wrappers.<UserEntity>lambdaQuery()
                .eq(UserEntity::getPhone, request.phone())) > 0;
        if (phoneExists) {
            throw new BusinessException(409, "该手机号已被注册");
        }

        UserEntity user = new UserEntity();
        user.setUsername(request.name());
        user.setNickname(request.name());
        user.setPhone(request.phone());
        user.setPasswordHash(PasswordUtil.hash(request.password()));
        user.setAvatar("");
        user.setLevel(1);
        user.setSignature("新来的小伙伴，还不会写签名。");
        user.setIntro("TA 很懒，什么都没留下。");
        user.setBannerStart("#7f7fd5");
        user.setBannerEnd("#91eae4");
        user.setFollowsCount(0);
        user.setFansCount(0);
        user.setLikesCount(0L);
        user.setRegisterTime(LocalDateTime.now());
        user.setCity("未知");
        userMapper.insert(user);

        String token = jwtUtil.createToken(user.getUserId());
        return new Dtos.AuthResult(token, userService.getProfile(user.getUserId()));
    }
}

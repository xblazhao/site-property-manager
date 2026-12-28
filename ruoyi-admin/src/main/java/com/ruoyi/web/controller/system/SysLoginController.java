package com.ruoyi.web.controller.system;

import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.wuye.config.AppConfig;
import com.ruoyi.wuye.service.BusinessService;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.domain.model.LoginBody;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.framework.web.service.LoginChallengeService;
import com.ruoyi.framework.web.service.TokenService;
import com.ruoyi.system.service.impl.SysMenuServiceImpl;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Locale;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import static com.ruoyi.wuye.util.RecordValues.str;

/** RuoYi authentication and menu contracts with a server-managed HttpOnly JWT. */
@RestController
@RequestMapping("/api")
public class SysLoginController {
    private final BusinessService business;
    private final TokenService tokens;
    private final LoginChallengeService challenges;
    private final SysMenuServiceImpl menus;
    private final boolean secure;
    private final com.ruoyi.system.mapper.SysOperLogMapper logs;

    public SysLoginController(BusinessService business, TokenService tokens, LoginChallengeService challenges,
                              SysMenuServiceImpl menus, AppConfig config, com.ruoyi.system.mapper.SysOperLogMapper logs) {
        this.logs = logs;
        this.business = business;
        this.tokens = tokens;
        this.challenges = challenges;
        this.menus = menus;
        this.secure = config.getBoolean("app.cookieSecure");
    }

    @GetMapping({"/captchaImage", "/captcha"})
    public AjaxResult captcha(HttpServletRequest request) {
        challenges.limit("captcha:" + request.getRemoteAddr(), 120);
        var challenge = challenges.newCaptcha();
        var result = AjaxResult.success();
        result.put("captchaEnabled", true);
        result.put("uuid", challenge.id());
        result.put("id", challenge.id());
        result.put("svg", challenge.svg());
        return result;
    }

    @PostMapping("/login")
    public AjaxResult login(@RequestBody LoginBody body, @AuthenticationPrincipal LoginUser old,
                            HttpServletRequest request, HttpServletResponse response) throws IOException {
        challenges.limit("login:" + request.getRemoteAddr(), 60);
        challenges.verifyCaptcha(str(body.getUuid()), str(body.getCode()).trim());
        String name = str(body.getUsername()).trim();
        if (name.length() > 128) throw new IllegalArgumentException("账号长度不合法");
        challenges.limit("name:" + name.toLowerCase(Locale.ROOT), 8);
        try {
            var identity = business.authenticate(name, str(body.getPassword()));
            String token = tokens.createToken(identity.id(), identity.version());
            if (old != null) tokens.delLoginUser(old.getToken());
            logs.insertLogininfor(name, request.getRemoteAddr(), "0", "登录");
            setCookie(response, token);
            return AjaxResult.success("登录成功");
        } catch (SecurityException e) {
            logs.insertLogininfor(name, request.getRemoteAddr(), "1", "登录");
            throw new BadCredentialsException("用户名或密码错误，或账户已停用");
        }
    }

    @GetMapping("/getInfo")
    public AjaxResult getInfo(@AuthenticationPrincipal LoginUser login) {
        var result = AjaxResult.success();
        result.put("user", login.getUser());
        result.put("roles", login.getUser().getRoles().stream().map(role -> role.getRoleKey()).toList());
        result.put("permissions", login.getPermissions());
        return result;
    }

    @GetMapping("/getRouters")
    public AjaxResult getRouters(@AuthenticationPrincipal LoginUser login) {
        return AjaxResult.success(menus.selectMenuTree(login.getPermissions()));
    }

    @PostMapping("/password")
    @Log(title = "修改密码", businessType = BusinessType.UPDATE)
    public AjaxResult changePassword(@AuthenticationPrincipal LoginUser login, @RequestBody Map<String, String> body,
                                     HttpServletResponse response) throws IOException {
        business.changePassword(login.getAccount(), str(body.get("oldPassword")), str(body.get("newPassword")));
        logout(login, response);
        return AjaxResult.success("密码修改成功");
    }

    @PostMapping("/logout")
    @Log(title = "退出", businessType = BusinessType.OTHER)
    public AjaxResult logout(@AuthenticationPrincipal LoginUser login, HttpServletResponse response) {
        tokens.delLoginUser(login.getToken());
        setCookie(response, "");
        return AjaxResult.success("已退出");
    }

    private void setCookie(HttpServletResponse response, String token) {
        var cookie = ResponseCookie.from(TokenService.COOKIE, token).httpOnly(true)
                .sameSite("Strict").path("/api/").secure(secure);
        if (token.isEmpty()) cookie.maxAge(0);
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.build().toString());
    }
}

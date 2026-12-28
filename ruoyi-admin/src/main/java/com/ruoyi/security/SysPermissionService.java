package com.ruoyi.security;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.framework.web.service.SessionStore;
import com.ruoyi.framework.web.service.TokenService;
import com.ruoyi.system.mapper.SysUserMapper;
import com.ruoyi.wuye.service.BusinessService;
import java.time.Duration;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * Intersect RuoYi grants with the user's active jobs, then check project scope on each operation.
 * Role, post and account changes rotate the cache generation in their MySQL transaction.
 */
@Service
public class SysPermissionService implements TokenService.Principals {
    private final BusinessService business;
    private final SysUserMapper directory;
    private final StringRedisTemplate redis;
    private final ObjectMapper json;

    public SysPermissionService(BusinessService business, SysUserMapper directory, ObjectMapper json,
                                StringRedisTemplate redis, @Value("${token.store}") String store) {
        this.business = business;
        this.directory = directory;
        this.json = json;
        this.redis = "redis".equals(store) ? redis : null;
    }

    private Set<String> permissionsFor(Long userId) {
        if (redis == null) return directory.selectMenuPermsByUserId(userId);
        String key = "wuye:permissions:" + directory.permissionVersion() + ":" + userId;
        String cached = redis.opsForValue().get(key);
        if (cached != null) {
            try { return json.readValue(cached, new TypeReference<Set<String>>() {}); }
            catch (JsonProcessingException invalid) { redis.delete(key); }
        }
        var permissions = directory.selectMenuPermsByUserId(userId);
        try {
            redis.opsForValue().set(key, json.writeValueAsString(permissions), Duration.ofMinutes(5));
        } catch (JsonProcessingException ignored) {
            // A serialization failure is a miss, never an authorization grant.
        }
        return permissions;
    }

    @Override
    public LoginUser load(SessionStore.Ticket ticket) {
        var account = business.sessionUser(new BusinessService.Identity(ticket.id(), ticket.version()));
        var sysUser = directory.selectUserByBusinessId(ticket.id());
        if (sysUser == null) throw new SecurityException("账户已停用");
        var effectiveRoles = business.roleKeys(account);
        sysUser.setRoles(directory.selectRolesByUserId(sysUser.getUserId()).stream()
                .filter(role -> effectiveRoles.containsKey(role.getRoleKey())).toList());
        Set<String> permissions = new TreeSet<>();
        var allowed = business.permissions(account);
        var rolePerms = permissionsFor(sysUser.getUserId());
        for (String code : directory.selectEnabledPermissions()) {
            String[] parts = code.split(":");
            if (parts.length != 3 || !allowed.contains(parts[1])) continue;
            boolean team = Set.of("users","positions").contains(parts[1]);
            if ("todo".equals(parts[1]) || rolePerms.contains(code)
                    || team && Set.of("access","list","add","edit").contains(parts[2])) {
                permissions.add(code);
            }
        }
        if (com.ruoyi.wuye.service.SearchDocument.modules().stream().anyMatch(module -> permissions.contains("wuye:"+module+":list"))) {
            permissions.add("wuye:search:access");
            permissions.add("wuye:search:list");
        }
        if (allowed.contains("workflowApprovals")) permissions.add("wuye:workflowApprovals:list");
        var principal = new LoginUser(sysUser.getUserId(), sysUser.getDeptId(), sysUser, permissions);
        principal.setAccount(account);
        return principal;
    }
}

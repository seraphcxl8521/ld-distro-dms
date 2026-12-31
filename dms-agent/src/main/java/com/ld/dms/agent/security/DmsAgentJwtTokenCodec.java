package com.ld.dms.agent.security;

import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.oauth.autoconfigure.AgentOAuthProperties;
import com.cxl.ai.copilot.oauth.security.AgentJwtTokenCodec;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.tenant.api.TenantQueryFacade;
import com.ld.dms.tenant.api.TenantUserSecuritySnapshot;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 扩展 kit 的 AgentJwtTokenCodec：签发 Agent Access Token 时附带 tnt_user.token_version（tv），
 * 配合 {@link DmsAgentTokenAuthenticator} 实现改密、停用、踢下线后的秒级熔断。
 */
@Component
public class DmsAgentJwtTokenCodec extends AgentJwtTokenCodec {

    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final Base64.Encoder BASE64_URL = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder BASE64_URL_DECODER = Base64.getUrlDecoder();
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String CLAIM_TOKEN_VERSION = "tv";
    private static final int DEFAULT_TOKEN_VERSION = 1;

    private final byte[] secretBytes;
    private final String issuer;
    private final TenantQueryFacade tenantQueryFacade;

    public DmsAgentJwtTokenCodec(AgentOAuthProperties properties, TenantQueryFacade tenantQueryFacade) {
        super(properties == null ? null : properties.getJwtSecret(),
                properties == null ? null : properties.getIssuer(),
                properties == null ? 0L : properties.getJwtClockSkewSeconds());
        this.secretBytes = properties.getJwtSecret().getBytes(StandardCharsets.UTF_8);
        String configuredIssuer = properties.getIssuer();
        this.issuer = configuredIssuer == null || configuredIssuer.isBlank() ? null : configuredIssuer.trim();
        this.tenantQueryFacade = tenantQueryFacade;
    }

    @Override
    public String issueAccessToken(String tenantId, String userId, String audience, String clientId,
                                   long grantId, List<String> scopes, Map<String, List<String>> resourceScopes,
                                   long ttlSeconds) {
        long tokenVersion = lookupTokenVersion(tenantId, userId);
        long now = Instant.now().getEpochSecond();
        Map<String, Object> header = new LinkedHashMap<>();
        header.put("alg", "HS256");
        header.put("typ", "JWT");
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("jti", UUID.randomUUID().toString());
        payload.put("tid", tenantId);
        payload.put("sub", userId);
        payload.put("aud", audience == null || audience.isBlank()
                ? PrincipalContext.DEFAULT_AUDIENCE : audience);
        payload.put("act", ACTOR_AGENT);
        payload.put("cid", clientId);
        payload.put("gid", grantId);
        payload.put(CLAIM_TOKEN_VERSION, tokenVersion);
        payload.put("scopes", scopes == null ? List.of() : List.copyOf(scopes));
        payload.put("resourceScopes", resourceScopes == null ? Map.of() : resourceScopes);
        if (issuer != null) {
            payload.put("iss", issuer);
        }
        payload.put("iat", now);
        payload.put("exp", now + Math.max(1, ttlSeconds));
        try {
            String headerPart = BASE64_URL.encodeToString(MAPPER.writeValueAsBytes(header));
            String payloadPart = BASE64_URL.encodeToString(MAPPER.writeValueAsBytes(payload));
            String signingInput = headerPart + "." + payloadPart;
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(secretBytes, HMAC_ALGORITHM));
            String signature = BASE64_URL.encodeToString(
                    mac.doFinal(signingInput.getBytes(StandardCharsets.UTF_8)));
            return signingInput + "." + signature;
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to sign Agent JWT", ex);
        }
    }

    /**
     * 从已验签的 JWT 载荷读取 token_version；缺失或非数字时返回 null（调用方必须拒绝）。
     */
    public static Long extractTokenVersion(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        String[] parts = token.trim().split("\\.");
        if (parts.length != 3) {
            return null;
        }
        try {
            JsonNode payload = MAPPER.readTree(BASE64_URL_DECODER.decode(parts[1]));
            JsonNode tv = payload.path(CLAIM_TOKEN_VERSION);
            return tv.isNumber() ? Long.valueOf(tv.asLong()) : null;
        } catch (Exception ex) {
            return null;
        }
    }

    private long lookupTokenVersion(String tenantId, String userId) {
        long tid;
        long uid;
        try {
            tid = Long.parseLong(tenantId);
            uid = Long.parseLong(userId);
        } catch (RuntimeException ex) {
            return DEFAULT_TOKEN_VERSION;
        }
        if (tid <= 0 || uid <= 0) {
            return DEFAULT_TOKEN_VERSION;
        }
        long version = TenantContext.runInTenant(tid, () -> (long) tenantQueryFacade
                .findTenantUserSecurity(tid, uid)
                .map(TenantUserSecuritySnapshot::tokenVersion)
                .orElse(DEFAULT_TOKEN_VERSION));
        return version;
    }
}

package com.ld.dms.distributor.domain;

import java.security.SecureRandom;

/**
 * 分销商编号与邀请码生成器：租户内唯一由调用方在冲突时重试兜底。
 */
public final class DistributorCodeGenerator {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final char[] NO_PREFIX_CHARS = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ".toCharArray();
    private static final char[] INVITE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray();
    private static final String DISTRIBUTOR_NO_PREFIX = "DST";
    private static final int DISTRIBUTOR_NO_RANDOM_LENGTH = 12;
    private static final int INVITE_CODE_LENGTH = 8;

    private DistributorCodeGenerator() {
    }

    public static String generateDistributorNo() {
        StringBuilder sb = new StringBuilder(DISTRIBUTOR_NO_PREFIX.length() + DISTRIBUTOR_NO_RANDOM_LENGTH);
        sb.append(DISTRIBUTOR_NO_PREFIX);
        for (int i = 0; i < DISTRIBUTOR_NO_RANDOM_LENGTH; i++) {
            sb.append(NO_PREFIX_CHARS[RANDOM.nextInt(NO_PREFIX_CHARS.length)]);
        }
        return sb.toString();
    }

    public static String generateInviteCode() {
        StringBuilder sb = new StringBuilder(INVITE_CODE_LENGTH);
        for (int i = 0; i < INVITE_CODE_LENGTH; i++) {
            sb.append(INVITE_CHARS[RANDOM.nextInt(INVITE_CHARS.length)]);
        }
        return sb.toString();
    }
}

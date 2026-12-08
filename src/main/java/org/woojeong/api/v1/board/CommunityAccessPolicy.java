package org.woojeong.api.v1.board;

import org.woojeong.config.security.user.WjUserInfo;

import java.util.Map;

/**
 * 커뮤니티 게시판 열람 규칙.
 * 방송실협조(category 4, type=file)는 로그인한 사용자만 목록·상세를 볼 수 있다.
 * 첨부파일은 S3 공개 URL이라 이 규칙으로 막히지 않는다(URL을 알면 받을 수 있음).
 */
public final class CommunityAccessPolicy {

    public static final int LOGIN_ONLY_CATEGORY = 4;
    public static final String LOGIN_ONLY_TYPE = "file";

    /** 로그아웃 상태의 전체 목록에서 로그인 전용 분류를 빼는 조건 */
    static final String EXCLUDE_LOGIN_ONLY_QUERY = "AND (category IS NULL OR category <> " + LOGIN_ONLY_CATEGORY + ") ";

    private CommunityAccessPolicy() {
    }

    public static boolean isLoggedIn(WjUserInfo user) {
        return user != null && user.getUser_idx() != null;
    }

    public static boolean isLoginOnlyType(String type) {
        return LOGIN_ONLY_TYPE.equals(type);
    }

    /** getCommunityBoard 결과(data)가 로그인 전용 분류의 글인지 */
    public static boolean isLoginOnlyBoard(Object data) {
        if (!(data instanceof Map)) {
            return false;
        }
        Object category = ((Map<?, ?>) data).get("category");
        if (category instanceof Number) {
            return ((Number) category).intValue() == LOGIN_ONLY_CATEGORY;
        }
        return category != null && String.valueOf(LOGIN_ONLY_CATEGORY).equals(String.valueOf(category).trim());
    }
}

package com.br.common.consts;

public class AuthConst {
    public static final String PROJECT_CODE = "aurora";

    /**
     * 前端Cookie名称
     */
    public static String COOKIE_NAME = PROJECT_CODE + "_cookie_key";

    /**
     * 钉钉 AccessToken 的 key
     */
    public static String DING_ACCESS_TOKEN = PROJECT_CODE + ":dingTalk:accessToken:";

    /**
     * 浏览器会话有效的Session时间
     */
    public static int BROWSER_SESSION_MAX_AGE = -1;

    /**
     * 会话保持1周
     */
    public static int SESSION_TIMEOUT = 7 *24 * 60 * 60;

    public static final String COOKIE_DOMAIN_NAME = "cookie.cookieDomainName";
}

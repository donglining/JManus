package com.br.common.util;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;

import java.util.Calendar;
import java.util.HashMap;
import java.util.Map;

@Slf4j
public class CookieKit {

    /**
     * 获取某个cookie
     */
    public static String getCookieDomain(HttpServletRequest req, String name) {
        Cookie[] cookies = req.getCookies();
        if (cookies == null)
            return null;

        Cookie cookie = null;
        for (int i = 0; i < cookies.length; i++) {
            cookie = cookies[i];
            if (cookie.getName().equalsIgnoreCase(name)) {
                return cookie.getDomain();
            }
        }
        return null;
    }

    public static String getCookieValue(HttpServletRequest request, String name) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null)
            return null;

        Cookie cookie = null;
        for (int i = 0; i < cookies.length; i++) {
            cookie = cookies[i];
            if (cookie.getName().equalsIgnoreCase(name)) {
                return cookie.getValue();
            }
        }
        return null;
    }

    /**
     * 获取某个cookie
     */
    public static Cookie getCookie(HttpServletRequest req, String name) {
        Cookie[] cookies = req.getCookies();
        if (cookies == null)
            return null;

        Cookie cookie = null;
        for (int i = 0; i < cookies.length; i++) {
            cookie = cookies[i];
            if (cookie.getName().equalsIgnoreCase(name)) {
                return cookie;
            }
        }
        return null;
    }

    /**
     * 判断COOKIE是否过期
     *
     * @param strDate
     *            上次访问的时间，格式：yyyy-MM-dd HH:mm:ss
     * @param minutes
     *            过期时间（以分为单位)
     * @return true 过期 false 未过
     */
    public static boolean isCookieExpire(String strDate, int minutes) {
        Calendar c = Calendar.getInstance();
        int year = Integer.parseInt(strDate.substring(0, 4));
        int month = Integer.parseInt(strDate.substring(5, 7)) - 1;
        int day = Integer.parseInt(strDate.substring(8, 10));
        int hour = Integer.parseInt(strDate.substring(11, 13));
        int minute = Integer.parseInt(strDate.substring(14, 16));
        int second = Integer.parseInt(strDate.substring(17));
        c.set(year, month, day, hour, minute, second);
        c.add(Calendar.MINUTE, minutes);
        return c.before(Calendar.getInstance());
    }

    //cookie set的时候，需要过滤下吗？ TODO
    public static String filterCookieValue(String value) {
        if (value != null) {
            value = value.replace("\r", "");
            value = value.replace("\n", "");
            value = value.replace("%0D", "");
            value = value.replace("%0A", "");
            value = value.replace("%0d", "");
            value = value.replace("%0a", "");
        }
        return value;
    }

    public static Cookie getCookieByName(HttpServletRequest request, String name) {
        Map<String, Cookie> cookieMap = CookieKit.readCookieMap(request);
        if (cookieMap.containsKey(name)) {
            Cookie cookie = (Cookie) cookieMap.get(name);
            return cookie;
        }

        return null;
    }

    public static void printCookie(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null || cookies.length == 0)
            return;

        for (int i = 0; i < cookies.length; i++) {
            Cookie cookie = cookies[i];
            log.info("Cookie[name=" + cookie.getName() + ", value=" + cookie.getValue() + "]");
        }
    }

    public static void setCookie(HttpServletResponse response, String name, String value, int iExpireDays) {
        try {
            Cookie cookie = new Cookie(name, value);
            if (iExpireDays != 0) {
                cookie.setMaxAge(iExpireDays * 24 * 60 * 60 * 1000);
            }
            cookie.setPath("/");
            cookie.setHttpOnly(true);
            response.addCookie(cookie);
            log.info("set cookie [" + name + "=" + value + "]");
        }
        catch (Exception e) {
            e.printStackTrace();
            log.error(String.format("set cookie failure. name = %s, value = %s , iExpireDays = %s", name, value, iExpireDays));
        }
    }

    public static void setCookie(HttpServletResponse response, String name, String value) {
        setCookie(response, name, value, 0);
    }

    public static String getCookie2(HttpServletRequest request, String name) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null || cookies.length == 0)
            return "";

        for (int i = 0; i < cookies.length; i++) {
            Cookie cookie = cookies[i];
            if (name.equals(cookie.getName())) {
                try {
                    // TODO
                    // return new StringUtils().decodeBASE64(cookie.getValue());
                    return cookie.getValue();
                }
                catch (Exception e) {
                    log.error("get cookie failure. name = " + name);
                    continue;
                }
                //return cookie.getValue();
            }
        }
        return "";
    }

    /**
     * 清除cookie
     */
    public static void clearCookie(HttpServletResponse response, String name,
                                   String domain) {
        CookieKit.setCookie(response, name, "", domain, 0);
    }

    /**浏览器会话有效的Session时间*/
    public static final int BROWSER_SESSION_MAX_AGE = -1;

    /**
     * 设置cookie
     */
    public static void setCookie(HttpServletResponse response, String name,
                                 String value, String domain, Integer expire) {
        Cookie cookie = new Cookie(name, value);
        cookie.setDomain(domain);
        cookie.setPath("/");
        if (expire!=null && expire >= 0) {
            cookie.setMaxAge(expire);
        }else{
            //浏览器会话有效
            cookie.setMaxAge(BROWSER_SESSION_MAX_AGE);
        }
        cookie.setHttpOnly(true);
        response.addCookie(cookie);
    }

    static Map<String, Cookie> readCookieMap(HttpServletRequest request) {
        Map<String, Cookie> cookieMap = new HashMap<String, Cookie>();
        Cookie[] cookies = request.getCookies();
        if (cookies != null) {
            for (Cookie cookie : cookies) {
                cookieMap.put(cookie.getName(), cookie);
            }
        }

        return cookieMap;
    }

}
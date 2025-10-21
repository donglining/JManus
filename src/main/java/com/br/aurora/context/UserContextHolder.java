package com.br.aurora.context;

import com.alibaba.fastjson.JSONObject;
import com.br.aurora.component.redis.RedisClientTemplate;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;

import java.util.concurrent.TimeUnit;

/**
 * 用户上下文持有者 使用 ThreadLocal 存储当前线程的用户上下文信息 类似 Spring Security 的 SecurityContextHolder
 */
@Slf4j
public class UserContextHolder {

	private static final ThreadLocal<UserContext> contextHolder = new ThreadLocal<>();

	/**
	 * 设置当前线程的用户上下文
	 * @param context 用户上下文
	 */
	public static void setContext(UserContext context) {
		contextHolder.set(context);
	}

	/**
	 * 获取当前线程的用户上下文
	 * @return 用户上下文，如果不存在则返回 null
	 */
	public static UserContext getContext() {
		return contextHolder.get();
	}

	/**
	 * 获取用户id
	 * @return
	 */
	public static String getUserId() {
		String userId = "lining.dong";
		UserContext context = getContext();
		if (context != null) {
			userId = context.getUserId();
		}
		return userId;
	}

	public static String getAuroraToken() {
		String userId = "";
		UserContext context = getContext();
		if (context != null) {
			userId = context.getAuroraToken();
		}
		return userId;
	}

	/**
	 * 清除当前线程的用户上下文 重要：请求结束后必须调用此方法，避免内存泄漏
	 */
	public static void clear() {
		contextHolder.remove();
	}

	/**
	 * 检查当前线程是否有用户上下文
	 * @return true 如果存在用户上下文
	 */
	public static boolean hasContext() {
		return contextHolder.get() != null;
	}

	public static void initContext(HttpServletRequest req, RedisClientTemplate redisClientTemplate,
			Integer sessionTimeoutSeconds, String cookieName) {
		// key过期，得不到用户
		// String key = CookieKit.getCookieValue(req, cookieName);
		String key = req.getHeader("Aurora-Token");
		log.info("initCurrentUser getCookieValue cookieName={}，key={} ", cookieName, key);
		if (StringUtils.isBlank(key)) {
			key = req.getParameter(cookieName);
			log.info("initCurrentUser getParameter cookieName={}，key={} ", cookieName, key);
		}
		if (StringUtils.isBlank(key)) {
			log.info("initCurrentUser isBlank key {}", key);
			return;
		}
		// 缓存过期，也得不到用户
		UserContext userContext = cacheUserInfo(redisClientTemplate, key);
		if (userContext != null) {
			redisClientTemplate.expire(key, sessionTimeoutSeconds, TimeUnit.SECONDS);
		}
	}

	public static UserContext cacheUserInfo(RedisClientTemplate redisClientTemplate, String userInfoKey) {
		// 缓存过期，也得不到用户
		String userInfoStr = (String) redisClientTemplate.get(userInfoKey);
		UserContext userContext = JSONObject.parseObject(userInfoStr, UserContext.class);
		if (userContext != null) {
			// 设置当前用户
			setContext(userContext);
			return userContext;
		}
		return null;
	}

}

package com.alibaba.cloud.ai.manus.event;

import com.alibaba.cloud.ai.manus.tool.UserInteractionTool;

public class UserInteractionCallEvent implements JmanusEvent {

	private UserInteractionTool.UserInteractionInput userInteractionInput;

	private long createTime;

	public UserInteractionCallEvent(UserInteractionTool.UserInteractionInput userInteractionInput) {
		this.userInteractionInput = userInteractionInput;
		this.createTime = System.currentTimeMillis();
	}

	public UserInteractionTool.UserInteractionInput getUserInteractionInput() {
		return userInteractionInput;
	}

	public long getCreateTime() {
		return createTime;
	}

}

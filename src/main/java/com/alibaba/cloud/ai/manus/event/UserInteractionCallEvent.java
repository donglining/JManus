package com.alibaba.cloud.ai.manus.event;

import com.alibaba.cloud.ai.manus.tool.UserInteractionTool;

public class UserInteractionCallEvent implements JmanusEvent {

	private String planId;
	private UserInteractionTool.UserInteractionInput userInteractionInput;

	private long createTime;

	public UserInteractionCallEvent(String planId, UserInteractionTool.UserInteractionInput userInteractionInput) {
		this.planId = planId;
		this.userInteractionInput = userInteractionInput;
		this.createTime = System.currentTimeMillis();
	}

	public UserInteractionTool.UserInteractionInput getUserInteractionInput() {
		return userInteractionInput;
	}

	public long getCreateTime() {
		return createTime;
	}

	public String getPlanId() {
		return planId;
	}

}

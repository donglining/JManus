package com.alibaba.cloud.ai.manus.event;

import com.alibaba.cloud.ai.manus.tool.UserFormTool;

public class UserFormCallEvent implements JmanusEvent {

	private UserFormTool.UserFormInput userFormInput;

	private long createTime;

	public UserFormCallEvent(UserFormTool.UserFormInput userFormInput) {
		this.userFormInput = userFormInput;
		this.createTime = System.currentTimeMillis();
	}

	public UserFormTool.UserFormInput getUserFormInput() {
		return userFormInput;
	}

	public long getCreateTime() {
		return createTime;
	}

}

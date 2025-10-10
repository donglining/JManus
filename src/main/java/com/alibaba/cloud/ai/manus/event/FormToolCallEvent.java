package com.alibaba.cloud.ai.manus.event;

import com.alibaba.cloud.ai.manus.tool.FormInputTool;

public class FormToolCallEvent implements JmanusEvent {

	private FormInputTool.UserFormInput userFormInput;

	private long createTime;	

	public FormToolCallEvent(FormInputTool.UserFormInput userFormInput) {
		this.userFormInput = userFormInput;
		this.createTime = System.currentTimeMillis();
	}

	public FormInputTool.UserFormInput getUserFormInput() {
		return userFormInput;
	}

	public long getCreateTime() {
		return createTime;
	}

}

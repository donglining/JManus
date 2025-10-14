package com.alibaba.cloud.ai.manus.event;

import com.alibaba.cloud.ai.manus.runtime.entity.vo.PlanExecutionResult;

public class PlanExecutionEvent implements JmanusEvent {
	private String planId;
	private PlanExecutionResult planExecutionResult;
	private long createTime;

	public PlanExecutionEvent(String planId,PlanExecutionResult planExecutionResult) {
		this.planId = planId;
		this.planExecutionResult = planExecutionResult;
		this.createTime = System.currentTimeMillis();
	}

	public String getPlanId() {
		return planId;
	}

	public PlanExecutionResult getPlanExecutionResult() {
		return planExecutionResult;
	}

	public long getCreateTime() {
		return createTime;
	}

}

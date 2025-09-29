package com.alibaba.cloud.ai.manus.event;

import com.alibaba.cloud.ai.manus.runtime.entity.vo.PlanExecutionResult;

public class PlanExecutionEvent implements JmanusEvent {
	private PlanExecutionResult planExecutionResult;
	private long createTime;

	public PlanExecutionEvent(PlanExecutionResult planExecutionResult) {
		this.planExecutionResult = planExecutionResult;
		this.createTime = System.currentTimeMillis();
	}

	public PlanExecutionResult getPlanExecutionResult() {
		return planExecutionResult;
	}

	public long getCreateTime() {
		return createTime;
	}

}

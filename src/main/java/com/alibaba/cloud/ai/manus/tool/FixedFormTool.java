/*
 * Copyright 2025 the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.alibaba.cloud.ai.manus.tool;

import com.alibaba.cloud.ai.manus.tool.code.ToolExecuteResult;
import com.alibaba.cloud.ai.manus.event.FormToolCallEvent;
import com.alibaba.cloud.ai.manus.event.JmanusEventPublisher;
import com.alibaba.cloud.ai.manus.tool.FormInputTool.InputItem;
import com.alibaba.cloud.ai.manus.tool.FormInputTool.InputType;
import com.alibaba.cloud.ai.manus.tool.FormInputTool.UserFormInput;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.openai.api.OpenAiApi;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 固定表单工具：调用预定义的请假申请表单
 */
public class FixedFormTool extends AbstractBaseTool<FixedFormTool.FixedFormInput> {

	private final ObjectMapper objectMapper;
	private final JmanusEventPublisher jmanusEventPublisher;
	private static final Logger log = LoggerFactory.getLogger(FixedFormTool.class);

	public static final String name = "fixed_leave_form";

	private String getToolParameters() {
		return """
				{
				    "type": "object",
				    "properties": {
				        "approveName": {
				            "type": "string",
				            "description": "请假人姓名，可以为空，如果为空则由用户填写"
				        },
				        "employeeId": {
				            "type": "string",
				            "description": "员工工号，可以为空，如果为空则由用户填写"
				        }
				    },
				    "required": []
				}
				""";
	}

	private String getToolDescription() {
		return """
				调用请假申请固定表单。该表单包含请假人、工号、请假类型、开始时间、结束时间、时长、请假理由等字段。
				LLM 可以提供请假人和工号信息来预填充表单，其他字段由用户在表单中填写。
				""";
	}

	public OpenAiApi.FunctionTool getToolDefinition() {
		OpenAiApi.FunctionTool.Function function = new OpenAiApi.FunctionTool.Function(
				getToolDescription(), name, getToolParameters());
		return new OpenAiApi.FunctionTool(function);
	}

	public static class FixedFormInput {
		private String approveName;
		private String employeeId;

		public FixedFormInput() {
		}

		public FixedFormInput(String approveName, String employeeId) {
			this.approveName = approveName;
			this.employeeId = employeeId;
		}

		public String getApproveName() {
			return approveName;
		}

		public void setApproveName(String approveName) {
			this.approveName = approveName;
		}

		public String getEmployeeId() {
			return employeeId;
		}

		public void setEmployeeId(String employeeId) {
			this.employeeId = employeeId;
		}
	}

	private FormInputTool.InputState inputState = FormInputTool.InputState.INPUT_RECEIVED;
	private UserFormInput currentFormDefinition;

	public FixedFormTool(ObjectMapper objectMapper, JmanusEventPublisher jmanusEventPublisher) {
		this.objectMapper = objectMapper;
		this.jmanusEventPublisher = jmanusEventPublisher;
	}

	private UserFormInput createFixedLeaveForm(FixedFormInput input) {
		List<InputItem> items = new ArrayList<>();

		// 1. 请假人
		InputItem approveNameItem = new InputItem();
		approveNameItem.setName("approveName");
		approveNameItem.setLabel("请假人");
		approveNameItem.setType(InputType.TEXT);
		approveNameItem.setValue(input.getApproveName() != null ? input.getApproveName() : "");
		approveNameItem.setRequired(false);
		approveNameItem.setPlaceholder("请假人姓名");
		items.add(approveNameItem);

		// 2. 工号
		InputItem employeeIdItem = new InputItem();
		employeeIdItem.setName("employeeId");
		employeeIdItem.setLabel("工号");
		employeeIdItem.setType(InputType.TEXT);
		employeeIdItem.setValue(input.getEmployeeId() != null ? input.getEmployeeId() : "");
		employeeIdItem.setRequired(false);
		employeeIdItem.setPlaceholder("员工工号");
		items.add(employeeIdItem);

		// 3. 请假类型
		InputItem leaveTypeItem = new InputItem();
		leaveTypeItem.setName("leaveType");
		leaveTypeItem.setLabel("请假类型");
		leaveTypeItem.setType(InputType.SELECT);
		leaveTypeItem.setValue("");
		leaveTypeItem.setRequired(true);
		leaveTypeItem.setPlaceholder("请选择请假类型");
		leaveTypeItem.setOptions(List.of("调休", "年假", "事假", "病假", "婚假", "产假", "陪产假", "丧假"));
		items.add(leaveTypeItem);

		// 4. 开始时间
		InputItem startDateItem = new InputItem();
		startDateItem.setName("startDate");
		startDateItem.setLabel("开始时间");
		startDateItem.setType(InputType.TEXT);
		startDateItem.setValue("");
		startDateItem.setRequired(true);
		startDateItem.setPlaceholder("请选择开始时间（如：2025-09-29 上午）");
		items.add(startDateItem);

		// 5. 结束时间
		InputItem endDateItem = new InputItem();
		endDateItem.setName("endDate");
		endDateItem.setLabel("结束时间");
		endDateItem.setType(InputType.TEXT);
		endDateItem.setValue("");
		endDateItem.setRequired(true);
		endDateItem.setPlaceholder("请选择结束时间（如：2025-09-29 下午）");
		items.add(endDateItem);

		// 6. 时长
		InputItem durationItem = new InputItem();
		durationItem.setName("duration");
		durationItem.setLabel("时长");
		durationItem.setType(InputType.TEXT);
		durationItem.setValue("");
		durationItem.setRequired(false);
		durationItem.setPlaceholder("系统自动计算（如：1天）");
		items.add(durationItem);

		// 7. 请假理由
		InputItem reasonItem = new InputItem();
		reasonItem.setName("reason");
		reasonItem.setLabel("请假理由");
		reasonItem.setType(InputType.TEXTAREA);
		reasonItem.setValue("");
		reasonItem.setRequired(true);
		reasonItem.setPlaceholder("请输入请假理由（最多8000字）");
		items.add(reasonItem);

		return new UserFormInput(items, "请输入请假申请所需的信息", "表单设计示例");
	}

	@Override
	public ToolExecuteResult run(FixedFormInput input) {
		log.info("FixedFormTool input: approveName={}, employeeId={}", 
				input.getApproveName(), input.getEmployeeId());

		this.currentFormDefinition = createFixedLeaveForm(input);
		this.inputState = FormInputTool.InputState.AWAITING_USER_INPUT;

		jmanusEventPublisher.publish(new FormToolCallEvent(currentPlanId, currentFormDefinition));

		try {
			String formJson = objectMapper.writeValueAsString(currentFormDefinition);
			return new ToolExecuteResult(formJson);
		}
		catch (Exception e) {
			log.error("Error serializing fixed form", e);
			return new ToolExecuteResult("{\"error\": \"Failed to process fixed form: " + e.getMessage() + "\"}");
		}
	}

	public void setUserFormInputValues(Map<String, String> submittedValues) {
		if (this.currentFormDefinition == null || this.currentFormDefinition.getInputs() == null) {
			log.warn("Cannot set user form input values: form definition is missing");
			return;
		}

		for (InputItem item : this.currentFormDefinition.getInputs()) {
			if (item.getName() != null && submittedValues.containsKey(item.getName())) {
				item.setValue(submittedValues.get(item.getName()));
			}
		}
	}

	public void markUserInputReceived() {
		this.inputState = FormInputTool.InputState.INPUT_RECEIVED;
	}

	public UserFormInput getCurrentFormDefinition() {
		return currentFormDefinition;
	}

	public Map<String, String> getFormValues() {
		Map<String, String> values = new HashMap<>();
		if (currentFormDefinition != null && currentFormDefinition.getInputs() != null) {
			for (InputItem item : currentFormDefinition.getInputs()) {
				if (item.getName() != null && item.getValue() != null) {
					values.put(item.getName(), item.getValue());
				}
			}
		}
		return values;
	}

	@Override
	public String getName() {
		return name;
	}

	@Override
	public String getDescription() {
		return getToolDescription();
	}

	@Override
	public String getParameters() {
		return getToolParameters();
	}

	@Override
	public Class<FixedFormInput> getInputType() {
		return FixedFormInput.class;
	}

	@Override
	public boolean isReturnDirect() {
		return true;
	}

	@Override
	public void cleanup(String planId) {
		this.currentFormDefinition = null;
		this.inputState = FormInputTool.InputState.INPUT_RECEIVED;
	}

	@Override
	public String getServiceGroup() {
		return "default-service-group";
	}

	@Override
	public String getCurrentToolStateString() {
		if (currentFormDefinition == null) {
			return String.format("FixedFormTool Status: No form active. Current state: %s", 
					inputState.toString());
		}
		try {
			return String.format("FixedFormTool Status: Leave request form active\nState: %s\nFields: %s",
					inputState.toString(),
					objectMapper.writeValueAsString(currentFormDefinition.getInputs()));
		}
		catch (Exception e) {
			log.error("Error serializing form state", e);
			return String.format("FixedFormTool Status: Error. State: %s", inputState.toString());
		}
	}

	@Override
	public boolean isSelectable() {
		return true;
	}
}


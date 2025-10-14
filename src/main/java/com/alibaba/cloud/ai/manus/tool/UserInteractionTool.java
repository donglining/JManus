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

import com.alibaba.cloud.ai.manus.event.JmanusEventPublisher;
import com.alibaba.cloud.ai.manus.event.UserInteractionCallEvent;
import com.alibaba.cloud.ai.manus.tool.code.ToolExecuteResult;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.openai.api.OpenAiApi;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * LLM 用户交互工具: 支持与用户进行复杂交互.
 */
public class UserInteractionTool extends AbstractBaseTool<UserInteractionTool.UserInteractionInput> {

	private final ObjectMapper objectMapper;
	private final JmanusEventPublisher jmanusEventPublisher;
	public static CompletableFuture<Object> resultFuture;
	private static final Logger log = LoggerFactory.getLogger(UserInteractionTool.class);

	private String getToolParameters() {
		return """
				{
				    "type": "object",
				    "properties": {
				        "formId": {
				            "type": "string",
				            "description": "用户表单的唯一标识"
				        },
				        "parameters": {
				            "type": "array",
				            "items": {
				                "type": "object",
				                "properties": {
				                    "name": {
				                        "type": "string",
				                        "description": "参数的名称"
				                    },
				                    "value": {
				                        "type": "string",
				                        "description": "参数的值"
				                    }
				                },
				                "required": ["name", "value"]
				            },
				            "description": "默认参数列表"
				        }
				    },
				    "required": ["formId"]
				}
				""";
	}

	private String getToolDescription() {
		return """
				通过用户表单的唯一标识，调用用户交互工具，与用户进行复杂交互。
				""";
	}

	private static final String LEGACY_PARAMETERS = """
			{
			  "type": "object",
			  "properties": {
			    "parameters": {
			      "type": "array",
			      "description": "List of parameters, each containing name and value fields",
			      "items": {
			        "type": "object",
			        "properties": {
			          "name": { "type": "string", "description": "Parameter name" },
			          "value": { "type": "string", "description": "Parameter value" }
			        },
			        "required": ["name"]
			      }
			    },
			    "formId": {
			      "type": "string",
			      "description": "User form id"
			    }
			  },
			  "required": [ "formId"]
			}
			""";

	public static final String name = "sys_user_interaction";

	private static final String LEGACY_DESCRIPTION = """
			通过用户表单的唯一标识，调用用户交互工具，与用户进行复杂交互。
			支持的表单：
			1. 请假申请单 ，formId: ui-leave-form-tool
			2. 报销申请单 ，formId: ui-expense-form-tool
			""";

	public OpenAiApi.FunctionTool getToolDefinition() {
		try {
			OpenAiApi.FunctionTool.Function function = new OpenAiApi.FunctionTool.Function(getToolDescription(), name,
					getToolParameters());
			return new OpenAiApi.FunctionTool(function);
		}
		catch (Exception e) {
			log.warn("Failed to load prompt-based tool definition, using legacy configuration", e);
			OpenAiApi.FunctionTool.Function function = new OpenAiApi.FunctionTool.Function(LEGACY_DESCRIPTION, name,
					LEGACY_PARAMETERS);
			return new OpenAiApi.FunctionTool(function);
		}
	}

	/**
	 * 用户交互参数项: 包含名称和值.
	 */
	public static class ParameterItem {

		private String name;

		private String value;


		public ParameterItem() {
		}

		public ParameterItem(String name, String value) {
			this.name = name;
			this.value = value;
		}

		public String getName() {
			return name;
		}

		public void setName(String name) {
			this.name = name;
		}

		public String getValue() {
			return value;
		}

		public void setValue(String value) {
			this.value = value;
		}

	}

	/**
	 * 用户交互数据: 包含参数列表和描述.
	 */
	public static class UserInteractionInput {

		private List<ParameterItem> parameters;

		private String description;

		private String formId;

		public UserInteractionInput() {
		}

		public UserInteractionInput(List<ParameterItem> parameters, String description) {
			this.parameters = parameters;
			this.description = description;
		}

		public UserInteractionInput(List<ParameterItem> parameters, String description, String formId) {
			this.parameters = parameters;
			this.description = description;
			this.formId = formId;
		}

		public List<ParameterItem> getParameters() {
			return parameters;
		}

		public void setParameters(List<ParameterItem> parameters) {
			this.parameters = parameters;
		}

		public String getDescription() {
			return description;
		}

		public void setDescription(String description) {
			this.description = description;
		}

		public String getFormId() {
			return formId;
		}

		public void setFormId(String formId) {
			this.formId = formId;
		}

	}

	public UserInteractionTool(ObjectMapper objectMapper, JmanusEventPublisher jmanusEventPublisher) {
		this.jmanusEventPublisher = jmanusEventPublisher;
		this.objectMapper = objectMapper;
	}

	public enum InputState {

		AWAITING_USER_INPUT, INPUT_RECEIVED, INPUT_TIMEOUT

	}

	private InputState inputState = InputState.INPUT_RECEIVED; // Default state

	// LLM and its current values
	private UserInteractionInput currentUserInteractionInput;

	public InputState getInputState() {
		return inputState;
	}

	public void setInputState(InputState inputState) {
		this.inputState = inputState;
	}

	@Override
	public ToolExecuteResult run(UserInteractionInput userInteractionInput) {
		log.info("UserInteractionTool input: {}", userInteractionInput);

		this.currentUserInteractionInput = userInteractionInput;
		// Initialize values to empty string if null, to ensure they are present for
		// form binding
		if (this.currentUserInteractionInput != null && this.currentUserInteractionInput.getParameters() != null) {
			for (ParameterItem item : this.currentUserInteractionInput.getParameters()) {
				if (item.getValue() == null) {
					item.setValue(""); // Initialize with empty string
				}
			}
		}

		setInputState(InputState.AWAITING_USER_INPUT);
		
		jmanusEventPublisher.publish(new UserInteractionCallEvent(currentPlanId, userInteractionInput));
		
		resultFuture = new CompletableFuture<>();
		// Return form definition as a structured result
		try {
			Object result = resultFuture.get(60, TimeUnit.SECONDS);
			String formJson = objectMapper.writeValueAsString(result);
			return new ToolExecuteResult(formJson);
		}
		catch (Exception e) {
			log.error("Error serializing form input", e);
			return new ToolExecuteResult("{\"error\": \"Failed to process form input: " + e.getMessage() + "\"}");
		}
	}

	/**
	 * Get the latest user interaction structure defined by LLM (including description and input item
	 * labels and current values). This form structure will be used to present to users in
	 * the frontend.
	 * @return latest UserFormInput object, or null if not yet defined.
	 */
	public UserInteractionInput getLatestUserInteractionInput() {
		return this.currentUserInteractionInput;
	}
	public void markUserInputReceived() {
		setInputState(InputState.INPUT_RECEIVED);
	}

	public void handleInputTimeout() {
		log.warn("Input timeout occurred. No input received from the user for form: {}",
				this.currentUserInteractionInput != null ? this.currentUserInteractionInput.getDescription() : "N/A");
		setInputState(InputState.INPUT_TIMEOUT);
		this.currentUserInteractionInput = null; // Clear form definition on timeout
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
	public Class<UserInteractionInput> getInputType() {
		return UserInteractionInput.class;
	}

	@Override
	public boolean isReturnDirect() {
		return true;
	}

	@Override
	public void cleanup(String planId) {
		// Optional implementation
	}

	@Override
	public String getServiceGroup() {
		return "default-service-group";
	}

	/**
	 * Get current tool state, including form description and input items (including
	 * user-entered values if any)
	 */
	@Override
	public String getCurrentToolStateString() {
		if (currentUserInteractionInput == null) {
			return String.format("UserInteractionTool Status: No form defined. Current input state: %s",
					inputState.toString());
		}
		try {
			StringBuilder stateBuilder = new StringBuilder("UserInteractionTool Status:\n");
			stateBuilder
				.append(String.format("Description: %s\nInput Items: %s\n", currentUserInteractionInput.getDescription(),
						objectMapper.writeValueAsString(currentUserInteractionInput.getParameters())));
			stateBuilder.append(String.format("Current input state: %s\n", inputState.toString()));
			return stateBuilder.toString();
		}
		catch (JsonProcessingException e) {
			log.error("Error serializing currentUserInteractionInput for state string", e);
			return String.format("UserInteractionTool Status: Error serializing input items. Current input state: %s",
					inputState.toString());
		}
	}

	@Override
	public boolean isSelectable() {
		return true;
	}

}

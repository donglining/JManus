package com.br.common.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 响应消息内容封装类
 * 支持不同类型的内容：文本、图片、音频、视频
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ResponseMessageContent {
    
    private String type;
    private String content;
    private String url;

    /**
     * 创建文本内容
     */
    public static ResponseMessageContent text(String content) {
        return new ResponseMessageContent("text", content, null);
    }

    /**
     * 创建图片内容
     */
    public static ResponseMessageContent image(String url) {
        return new ResponseMessageContent("image", null, url);
    }

    /**
     * 创建音频内容
     */
    public static ResponseMessageContent audio(String url) {
        return new ResponseMessageContent("audio", null, url);
    }

    /**
     * 创建视频内容
     */
    public static ResponseMessageContent video(String url) {
        return new ResponseMessageContent("video", null, url);
    }
}


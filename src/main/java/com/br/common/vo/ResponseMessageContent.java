package com.br.common.vo;

public class ResponseMessageContent {
    static final String TYPE_TEXT = "text";
    static final String TYPE_IMAGE = "image";
    static final String TYPE_AUDIO = "audio";
    static final String TYPE_VIDEO = "video";

    private final String type;
    private final String content;

    public ResponseMessageContent(String type, String content) {
        this.type = type;
        this.content = content;
    }

    public String getType() {
        return type;
    }

    public String getContent() {
        return content;
    }


    public static ResponseMessageContent text(String content) {
        return new ResponseMessageContent(TYPE_TEXT, content);
    }

    public static ResponseMessageContent image(String url) {
        return new ResponseMessageContent(TYPE_IMAGE, url);
    }

    public static ResponseMessageContent audio(String url) {
        return new ResponseMessageContent(TYPE_AUDIO, url);
    }

    public static ResponseMessageContent video(String url) {
        return new ResponseMessageContent(TYPE_VIDEO, url);
    }

}

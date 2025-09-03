package com.example.webrtc01.utils;
public class DataModel {
    private String target;
    private String sender;
    private String data;
    private DataModelType type;

    //added02
    private String sdpMid;
    private int sdpMLineIndex;

    //added02

    public DataModel(String target, String sender, String data, DataModelType type) {
        this.target = target;
        this.sender = sender;
        this.data = data;
        this.type = type;
    }

    //added02
    public DataModel(String target, String sender, String data, DataModelType type, String sdpMid, int sdpMLineIndex) {
        this.target = target;
        this.sender = sender;
        this.data = data;
        this.type = type;
        this.sdpMid = sdpMid;
        this.sdpMLineIndex = sdpMLineIndex;
    }

    public String getSdpMid() { return sdpMid; }
    public int getSdpMLineIndex() { return sdpMLineIndex; }

    //added02

    public String getTarget() {
        return target;
    }

    public void setTarget(String target) {
        this.target = target;
    }

    public String getSender() {
        return sender;
    }

    public void setSender(String sender) {
        this.sender = sender;
    }

    public String getData() {
        return data;
    }

    public void setData(String data) {
        this.data = data;
    }

    public DataModelType getType() {
        return type;
    }

    public void setType(DataModelType type) {
        this.type = type;
    }
}
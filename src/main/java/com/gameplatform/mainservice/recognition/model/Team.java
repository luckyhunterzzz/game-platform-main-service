package com.gameplatform.mainservice.recognition.model;

public enum Team {
    BLUE, RED;

    public Team opposite() {
        return this == BLUE ? RED : BLUE;
    }
}

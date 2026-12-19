package com.gameplatform.mainservice.recognition.dto.response;

import com.gameplatform.mainservice.recognition.model.Team;

public record AttackRow(String leftName, Integer score, String rightName, Team team,
                        String leftPattern, String rightPattern) {}

package com.gameplatform.mainservice.recognition.controller;

import com.gameplatform.mainservice.recognition.model.WarHistory;
import com.gameplatform.mainservice.recognition.service.WarHistoryService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/recognition/history")
public class AdminWarHistoryController {
    private final WarHistoryService service;

    @GetMapping
    public WarHistory get(Principal principal) {
        return service.get(principal.getName());
    }

    @PutMapping
    public WarHistory save(Principal principal, @Valid @RequestBody WarHistory history) {
        return service.save(principal.getName(), history);
    }
}

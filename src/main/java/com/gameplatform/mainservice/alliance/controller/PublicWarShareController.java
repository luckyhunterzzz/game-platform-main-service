package com.gameplatform.mainservice.alliance.controller;

import com.gameplatform.mainservice.alliance.service.WarShareService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/public/alliance-war-shares")
public class PublicWarShareController {
    private final WarShareService shares;

    @GetMapping("/{token}")
    public ResponseEntity<WarShareService.Report> read(@PathVariable UUID token) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(shares.read(token));
    }
}

package com.gameplatform.mainservice.hero.controller;

import com.gameplatform.mainservice.hero.domain.enums.HeroLanguage;
import com.gameplatform.mainservice.hero.dto.request.BugReportCreateRequest;
import com.gameplatform.mainservice.hero.dto.request.HeroBatchLookupRequest;
import com.gameplatform.mainservice.hero.dto.request.HeroStatCalculationRequest;
import com.gameplatform.mainservice.hero.dto.response.*;
import jakarta.validation.Valid;
import com.gameplatform.mainservice.hero.service.HeroPublicService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/public/heroes")
@RequiredArgsConstructor
public class HeroPublicController {

    private final HeroPublicService heroPublicService;

    @GetMapping("/names")
    public ResponseEntity<List<HeroLookupResponse>> getNames(
            @RequestParam(defaultValue = "RU") HeroLanguage language
    ) {
        return ResponseEntity.ok(heroPublicService.getNames(language));
    }

    @PostMapping("/batch")
    public ResponseEntity<List<HeroCardResponse>> getHeroesBatch(
            @RequestParam(defaultValue = "RU") HeroLanguage language,
            @RequestParam(defaultValue = "false") boolean includeDrafts,
            @RequestBody @Valid HeroBatchLookupRequest request
    ) {
        return ResponseEntity.ok(heroPublicService.getHeroesBatch(language, includeDrafts, request));
    }

    @GetMapping("/search")
    public ResponseEntity<List<HeroLookupResponse>> search(
            @RequestParam String query,
            @RequestParam(defaultValue = "10") int limit,
            @RequestParam(defaultValue = "RU") HeroLanguage language
    ) {
        return ResponseEntity.ok(heroPublicService.search(query, limit, language));
    }

    @GetMapping("/filters")
    public ResponseEntity<HeroCatalogFiltersResponse> getFilters(
            @RequestParam(defaultValue = "RU") HeroLanguage language
    ) {
        return ResponseEntity.ok(heroPublicService.getFilters(language));
    }

    @GetMapping("/{slug:^(?!filters$|search$|names$)[a-z0-9-]+$}")
    public ResponseEntity<HeroDetailsResponse> getDetails(
            @PathVariable String slug,
            @RequestParam(defaultValue = "RU") HeroLanguage language,
            @RequestParam(defaultValue = "false") boolean includeDrafts,
            @RequestParam(defaultValue = "false") boolean includeBeta
    ) {
        return ResponseEntity.ok(heroPublicService.getDetails(slug, language, includeDrafts, includeBeta));
    }

    @PostMapping("/{slug:^(?!filters$|search$|names$)[a-z0-9-]+$}/report")
    @ResponseStatus(HttpStatus.CREATED)
    public void createBugReport(
            @PathVariable String slug,
            @RequestBody @Valid BugReportCreateRequest request
    ) {
        heroPublicService.createBugReport(slug, request);
    }

    @PostMapping("/{slug:^(?!filters$|search$|names$)[a-z0-9-]+$}/stats/calculate")
    public ResponseEntity<HeroStatCalculationResponse> calculateStats(
            @PathVariable String slug,
            @RequestParam(defaultValue = "RU") HeroLanguage language,
            @RequestParam(defaultValue = "false") boolean includeDrafts,
            @RequestParam(defaultValue = "false") boolean includeBeta,
            @RequestBody @Valid HeroStatCalculationRequest request
    ) {
        return ResponseEntity.ok(heroPublicService.calculateStats(slug, language, includeDrafts, includeBeta, request));
    }

    @GetMapping
    public ResponseEntity<HeroPageResponse> getHeroes(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "12") int size,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) List<Long> elementIds,
            @RequestParam(required = false) List<Long> rarityIds,
            @RequestParam(required = false) List<Long> heroClassIds,
            @RequestParam(required = false) List<Long> familyIds,
            @RequestParam(required = false) List<Long> manaSpeedIds,
            @RequestParam(required = false) List<Long> alphaTalentIds,
            @RequestParam(required = false) List<Long> roleGroupIds,
            @RequestParam(required = false) List<Long> tagIds,
            @RequestParam(defaultValue = "false") boolean includeDrafts,
            @RequestParam(defaultValue = "false") boolean includeBeta,
            @RequestParam(defaultValue = "RU") HeroLanguage language
    ) {
        return ResponseEntity.ok(heroPublicService.getHeroes(
                page,
                size,
                language,
                search,
                elementIds,
                rarityIds,
                heroClassIds,
                familyIds,
                manaSpeedIds,
                alphaTalentIds,
                roleGroupIds,
                tagIds,
                includeDrafts,
                includeBeta
        ));
    }

    @GetMapping("/{slug:^(?!filters$|search$|names$)[a-z0-9-]+$}/variants")
    public ResponseEntity<HeroVariantsResponse> getVariants(
            @PathVariable String slug,
            @RequestParam(defaultValue = "RU") HeroLanguage language,
            @RequestParam(defaultValue = "false") boolean includeDrafts,
            @RequestParam(defaultValue = "false") boolean includeBeta
    ) {
        return ResponseEntity.ok(heroPublicService.getVariants(slug, language, includeDrafts, includeBeta));
    }
}

package com.gameplatform.mainservice.hero.service;

import com.gameplatform.mainservice.hero.controller.HeroPublicController;
import com.gameplatform.mainservice.hero.converter.HeroPublicResponseConverter;
import com.gameplatform.mainservice.hero.domain.enums.HeroLanguage;
import com.gameplatform.mainservice.hero.repository.HeroRepository;
import com.gameplatform.mainservice.settings.service.HeroPublicVisibilityService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class HeroPublicVisibilityTest {

    @Mock private HeroPublicVisibilityService settings;
    @Mock private HeroRepository heroes;
    @Mock private HeroPublicResponseConverter converter;
    @Mock private ObjectProvider<HeroPublicService> self;
    @InjectMocks private HeroPublicService service;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new HeroPublicController(service)).build();
    }

    @Test
    void betaIsOptInAndDoesNotGrantAccessToDrafts() throws Exception {
        when(self.getObject()).thenReturn(service);
        expectCatalogStatuses(List.of("READY"));
        mvc.perform(get("/api/v1/public/heroes")).andExpect(status().isOk());

        expectCatalogStatuses(List.of("READY", "BETA"));
        mvc.perform(get("/api/v1/public/heroes?includeBeta=true&includeDrafts=true")).andExpect(status().isOk());
    }

    @Test
    void betaAndGlobalDraftVisibilityAreIndependent() throws Exception {
        when(self.getObject()).thenReturn(service);
        when(settings.isDraftVisibleInPublicCatalog()).thenReturn(true);
        expectCatalogStatuses(List.of("DRAFT", "READY"));
        mvc.perform(get("/api/v1/public/heroes")).andExpect(status().isOk());
        expectCatalogStatuses(List.of("DRAFT", "READY", "BETA"));
        mvc.perform(get("/api/v1/public/heroes?includeBeta=true")).andExpect(status().isOk());
    }

    @Test
    void simulatorIncludesBetaVariantsWhileCatalogRequiresOptIn() {
        HeroPublicService cached = mock(HeroPublicService.class);
        when(self.getObject()).thenReturn(cached);
        service.getSummonVariants("hero", HeroLanguage.RU);
        service.getVariants("hero", HeroLanguage.RU, false, false);
        service.getVariants("hero", HeroLanguage.RU, false, true);
        verify(cached).getVariantsCached("hero", HeroLanguage.RU, new HeroCatalogVisibility(true, true));
        verify(cached).getVariantsCached("hero", HeroLanguage.RU, new HeroCatalogVisibility(false, false));
        verify(cached).getVariantsCached("hero", HeroLanguage.RU, new HeroCatalogVisibility(false, true));
    }

    private void expectCatalogStatuses(List<String> statuses) {
        when(heroes.findHeroCards(eq("ru"), isNull(),
                anyList(), anyBoolean(), anyList(), anyBoolean(), anyList(), anyBoolean(), anyList(), anyBoolean(),
                anyList(), anyBoolean(), anyList(), anyBoolean(), anyList(), anyBoolean(), anyList(), anyBoolean(),
                eq(statuses), eq(PageRequest.of(0, 12)))).thenReturn(Page.empty(PageRequest.of(0, 12)));
    }
}

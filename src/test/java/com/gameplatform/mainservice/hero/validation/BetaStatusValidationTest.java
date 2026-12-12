package com.gameplatform.mainservice.hero.validation;

import com.gameplatform.mainservice.common.domain.enums.ContentStatus;
import com.gameplatform.mainservice.exception.exceptions.BusinessValidationException;
import com.gameplatform.mainservice.hero.dto.request.HeroUpsertRequest;
import com.gameplatform.mainservice.hero.repository.HeroRepository;
import com.gameplatform.mainservice.summon.dto.request.SummonCreateRequest;
import com.gameplatform.mainservice.summon.dto.request.SummonVariantCloneRequest;
import com.gameplatform.mainservice.summon.dto.request.SummonVariantUpdateRequest;
import com.gameplatform.mainservice.summon.validation.SummonValidator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BetaStatusValidationTest {
    @Mock private HeroRepository heroes;
    @InjectMocks private HeroValidator heroValidator;
    @InjectMocks private SummonValidator summonValidator;

    @Test
    void betaRequiresReleaseDateOnCreateAndUpdate() {
        HeroUpsertRequest request = mock(HeroUpsertRequest.class);
        when(request.status()).thenReturn(ContentStatus.BETA);
        assertThatThrownBy(() -> heroValidator.validateCreate(request, "beta"))
                .isInstanceOf(BusinessValidationException.class).hasMessageContaining("releaseDate");
        assertThatThrownBy(() -> heroValidator.validateUpdate(1L, request, "beta"))
                .isInstanceOf(BusinessValidationException.class).hasMessageContaining("releaseDate");
    }

    @Test
    void betaCannotBeAssignedToSummonsOrVariants() {
        SummonCreateRequest request = mock(SummonCreateRequest.class);
        SummonVariantCloneRequest clone = mock(SummonVariantCloneRequest.class);
        SummonVariantUpdateRequest update = mock(SummonVariantUpdateRequest.class);
        when(request.status()).thenReturn(ContentStatus.BETA);
        when(clone.status()).thenReturn(ContentStatus.BETA);
        when(update.status()).thenReturn(ContentStatus.BETA);
        assertThatThrownBy(() -> summonValidator.validateCreate(request))
                .isInstanceOf(BusinessValidationException.class).hasMessageContaining("BETA");
        assertThatThrownBy(() -> summonValidator.validateUpdate(UUID.randomUUID(), request))
                .isInstanceOf(BusinessValidationException.class).hasMessageContaining("BETA");
        assertThatThrownBy(() -> summonValidator.validateVariantClone(clone))
                .isInstanceOf(BusinessValidationException.class).hasMessageContaining("BETA");
        assertThatThrownBy(() -> summonValidator.validateVariantUpdate(update))
                .isInstanceOf(BusinessValidationException.class).hasMessageContaining("BETA");
    }
}

package com.gameplatform.mainservice.hero.service;

import com.gameplatform.mainservice.common.domain.enums.ContentStatus;
import com.gameplatform.mainservice.exception.exceptions.NotFoundException;
import com.gameplatform.mainservice.hero.domain.entity.Hero;
import com.gameplatform.mainservice.hero.domain.entity.Rarity;
import com.gameplatform.mainservice.hero.domain.entity.RarityEvolutionMultiplier;
import com.gameplatform.mainservice.hero.domain.enums.EvolutionStageCode;
import com.gameplatform.mainservice.hero.dto.request.HeroStatCalculationRequest;
import com.gameplatform.mainservice.hero.dto.response.HeroStatCalculationResponse;
import com.gameplatform.mainservice.hero.repository.HeroClassEmblemBonusProfileRepository;
import com.gameplatform.mainservice.hero.repository.HeroRepository;
import com.gameplatform.mainservice.hero.repository.RarityEvolutionMultiplierRepository;
import com.gameplatform.mainservice.hero.repository.RarityRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HeroStatCalculationServiceTest {

    @Mock private HeroRepository heroRepository;
    @Mock private RarityRepository rarityRepository;
    @Mock private RarityEvolutionMultiplierRepository rarityEvolutionMultiplierRepository;
    @Mock private HeroClassEmblemBonusProfileRepository heroClassEmblemBonusProfileRepository;

    private HeroStatCalculationService service;

    @BeforeEach
    void setUp() {
        service = new HeroStatCalculationService(
                heroRepository,
                rarityRepository,
                rarityEvolutionMultiplierRepository,
                heroClassEmblemBonusProfileRepository
        );
    }

    @Test
    void shouldNotApplyBetaCostumeByIdWhenBetaIsOff() {
        Hero hero = Hero.builder().id(1L).status(ContentStatus.READY).rarityId(5L)
                .baseAttack(100).baseArmor(100).baseHp(100).build();
        Hero costume = Hero.builder().id(2L).baseHeroId(1L).isCostume(true).status(ContentStatus.BETA).build();
        when(heroRepository.findById(1L)).thenReturn(Optional.of(hero));
        when(heroRepository.findById(2L)).thenReturn(Optional.of(costume));
        EvolutionStageCode stage = EvolutionStageCode.ASCENSION_4_80;
        when(rarityEvolutionMultiplierRepository.findByRarityIdAndStageCode(5L, stage))
                .thenReturn(Optional.of(multiplier(5L, stage, "1.0")));

        assertThatThrownBy(() -> service.calculate(1L, new HeroStatCalculationRequest(stage, 2L, null, false),
                List.of(ContentStatus.READY)))
                .isInstanceOf(NotFoundException.class).hasMessageContaining("Costume hero");
    }

    @Test
    void shouldRoundOnlyAfterScalingStatsBetweenEvolutionStages() {
        long heroId = 1L;
        long rarityId = 5L;
        Hero hero = Hero.builder()
                .id(heroId)
                .rarityId(rarityId)
                .heroClassId(10L)
                .baseAttack(1346)
                .baseArmor(1315)
                .baseHp(2711)
                .isCostume(false)
                .build();

        when(heroRepository.findById(heroId)).thenReturn(Optional.of(hero));
        when(rarityRepository.findById(rarityId)).thenReturn(Optional.of(
                Rarity.builder().id(rarityId).stars(5).build()
        ));
        when(rarityEvolutionMultiplierRepository.findByRarityIdAndStageCode(
                rarityId,
                EvolutionStageCode.ASCENSION_4_80
        )).thenReturn(Optional.of(multiplier(rarityId, EvolutionStageCode.ASCENSION_4_80, "2.06")));
        when(rarityEvolutionMultiplierRepository.findByRarityIdAndStageCode(
                rarityId,
                EvolutionStageCode.ASCENSION_4_90
        )).thenReturn(Optional.of(multiplier(rarityId, EvolutionStageCode.ASCENSION_4_90, "2.54")));

        HeroStatCalculationResponse response = service.calculate(
                heroId,
                new HeroStatCalculationRequest(EvolutionStageCode.ASCENSION_4_90, null, null, false)
        );

        assertThat(response.stageStats().attack()).isEqualTo(1660);
        assertThat(response.stageStats().armor()).isEqualTo(1621);
        assertThat(response.stageStats().hp()).isEqualTo(3343);
        assertThat(response.finalPower()).isEqualTo(1627);
    }

    private RarityEvolutionMultiplier multiplier(
            long rarityId,
            EvolutionStageCode stageCode,
            String value
    ) {
        BigDecimal multiplier = new BigDecimal(value);
        return RarityEvolutionMultiplier.builder()
                .rarityId(rarityId)
                .stageCode(stageCode)
                .attackMultiplier(multiplier)
                .armorMultiplier(multiplier)
                .hpMultiplier(multiplier)
                .build();
    }
}

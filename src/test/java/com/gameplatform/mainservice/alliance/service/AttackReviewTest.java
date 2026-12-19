package com.gameplatform.mainservice.alliance.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.gameplatform.mainservice.alliance.controller.AllianceController.ReviewedScan;
import com.gameplatform.mainservice.alliance.dto.AllianceHistory;
import com.gameplatform.mainservice.alliance.dto.AllianceHistory.Attack;
import com.gameplatform.mainservice.alliance.dto.AllianceHistory.Outcome;
import com.gameplatform.mainservice.recognition.dto.response.AttackRow;
import com.gameplatform.mainservice.recognition.dto.response.ScanResponse;
import com.gameplatform.mainservice.recognition.model.Team;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AttackReviewTest {
    private final AttackReview review = new AttackReview();
    private final ObjectMapper json = new ObjectMapper();

    private AttackRow blue(String player, Integer score) {
        return new AttackRow(player, score, "Unknown", Team.BLUE, null, null);
    }

    @Test
    void previousCorrectionFindsPossibleOverlapWithoutChangingInput() {
        review.learn(Team.BLUE, "Nebo[ЛС]", "Nebo[JIC]", null);
        review.remember(blue("Nebo[ЛС]", 62), 7);
        var scanned = blue("Nebo[JIC]", 62);
        review.remember(blue("Влад", 45), 8);
        var findings = review.review("5", List.of(scanned, blue("Влад", 45)), true).findings();
        assertThat(findings).hasSize(2);
        assertThat(findings.get(0).left().name()).isEqualTo("Nebo[ЛС]");
        assertThat(findings.get(0).savedRow()).isEqualTo(7);
        assertThat(findings.get(1).savedRow()).isEqualTo(8);
        assertThat(scanned.leftName()).isEqualTo("Nebo[JIC]");
    }

    @Test
    void isolatedHitsAndNonAdjacentMatchesAreNotDuplicates() {
        var a = blue("A", 60);
        var b = blue("B", 48);
        review.remember(a, 0);
        review.remember(b, 2);
        assertThat(review.review("1", List.of(a, b, a), false).findings()).isEmpty();
        assertThat(review.review("1", List.of(a, b, a, b), false).findings())
                .extracting(AttackReview.Finding::earlierRow).containsExactly(0, 1);
    }

    @Test
    void incompleteRowsDifferentScoresAndOppositeTeamsAreNotDuplicates() {
        review.remember(blue("Влад", 60), 0);
        var rows = List.of(blue("Влад", 61), blue("Влад", null), blue(null, 60),
                new AttackRow("Влад", 60, "Unknown", Team.RED, null, null));
        assertThat(review.review("1", rows, true).findings()).isEmpty();
    }

    @Test
    void ambiguousAliasesAndOtherTeamNamesAreNotSuggested() {
        review.learn(Team.BLUE, "Alex", "abc", null);
        review.learn(Team.BLUE, "Алексей", "abc", null);
        review.learn(Team.RED, "Player", "xyz", null);
        assertThat(review.review("0", List.of(blue("abc", 1), blue("xyz", 1)), true).findings()).isEmpty();
    }

    @Test
    void similarityRequiresOneUniqueCandidate() {
        review.learn(Team.BLUE, "Hunter", null, null);
        var rows = List.of(blue("Hunte", 0));
        assertThat(review.review("0", rows, true).findings().get(0).left().name()).isEqualTo("Hunter");
        review.learn(Team.BLUE, "HunteX", null, null);
        assertThat(review.review("0", rows, true).findings()).isEmpty();
    }

    @Test
    void reportsDoNotChangeLegacyScanFields() throws Exception {
        var rows = List.of(blue("Влад", 60));
        var scan = new ScanResponse("test.png", 50, 50, 100, "TESSERACT", List.of("rus"), 5, "Влад", rows);
        var response = json.readTree(json.writeValueAsString(new ReviewedScan(scan, review.review("2", rows, true))));
        assertThat(response.path("rawText").asText()).isEqualTo("Влад");
        assertThat(response.path("rows").size()).isOne();
        assertThat(response.path("review").path("revision").asText()).isEqualTo("2");
    }

    @Test
    void oldPayloadDoesNotInferVictoryFromPoints() throws Exception {
        var history = json.readValue("""
                {"revision":"0","attacks":[{"leftName":"Влад","rightName":"Unknown","score":65,"team":"BLUE"}]}
                """, AllianceHistory.class);
        assertThat(history.attacks().get(0).outcome()).isEqualTo(Outcome.UNKNOWN);
    }

    @Test
    void outcomesRoundTripWithoutTrustingDerivedFields() throws Exception {
        for (boolean defeated : List.of(true, false)) {
            for (boolean cleanup : List.of(true, false)) {
                var attack = new Attack("Alex", 35, "敵", Team.BLUE, null, null, null, null, defeated, cleanup);
                var expected = defeated ? (cleanup ? Outcome.SUCCESS_CLEANUP : Outcome.SUCCESS_ONE_SHOT)
                        : (cleanup ? Outcome.FAIL_CLEANUP : Outcome.FAIL_FULL_ATTACK);
                var encoded = json.writeValueAsString(attack);
                assertThat(json.readTree(encoded).path("outcome").asText()).isEqualTo(expected.name());
                assertThat(json.readValue(encoded, Attack.class)).isEqualTo(attack);
            }
        }
    }
}

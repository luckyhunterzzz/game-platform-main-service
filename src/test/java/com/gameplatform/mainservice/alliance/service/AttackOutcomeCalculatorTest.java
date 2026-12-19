package com.gameplatform.mainservice.alliance.service;

import com.gameplatform.mainservice.alliance.dto.AllianceHistory.Attack;
import com.gameplatform.mainservice.alliance.dto.AttackPreview;
import com.gameplatform.mainservice.recognition.dto.response.AttackRow;
import com.gameplatform.mainservice.recognition.model.Team;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;

import static com.gameplatform.mainservice.alliance.dto.AllianceHistory.Outcome.*;
import static com.gameplatform.mainservice.recognition.model.Team.*;
import static org.junit.jupiter.api.Assertions.*;

class AttackOutcomeCalculatorTest {
    private Attack hit(Team team, String target, Integer points) {
        return new Attack("A", points, target, team, null, null, null, null, null, null);
    }

    private List<Attack> calculate(boolean newest, Attack... rows) {
        return AttackOutcomeCalculator.calculate(List.of(rows), 30, 20, newest, Map.of("alt", "B"));
    }

    @Test void scanPreviewMatchesSavedHistoryInEitherDirection() {
        var saved = List.of(hit(RED, "B", 30));
        var scan = List.of(new AttackRow(null, 20, "8", RED, null, null));
        var finding = new AttackReview.Finding(0, null, new AttackReview.Suggestion("B", "ALIAS"), null, null);
        var report = new AttackReview.Report("1", List.of(finding));
        var settings = new AllianceAttackService.Settings(30, 20, false);
        for (boolean reverse : List.of(false, true)) {
            var request = AllianceReviewService.scanPreview(scan, report, reverse, reverse);
            var preview = settings.evaluate("1", saved, request, Map.of());
            assertEquals(1, preview.attacks().size());
            var attack = preview.attacks().getFirst();
            assertEquals("UNKNOWN", attack.leftName());
            assertEquals(SUCCESS_CLEANUP, attack.outcome());
            var full = new AttackPreview("1", request.attacks(), reverse, false, true);
            assertEquals(FAIL_FULL_ATTACK, settings.evaluate("1", saved, full, Map.of()).attacks().getFirst().outcome());
            var confirmed = new AllianceAttackService.Settings(30, 20, reverse);
            var incoming = request.attacks().getFirst().attack();
            var combined = reverse ? List.of(incoming, saved.getFirst()) : List.of(saved.getFirst(), incoming);
            assertEquals(attack, confirmed.evaluate("2", combined, null, Map.of()).attacks().get(reverse ? 0 : 1));
        }
    }

    @Test void statisticsExcludeUnknownResultsFromSuccessRateAndCountDefensesSeparately() {
        var counter = new AllianceStatisticsService.Counter();
        var rows = calculate(false, hit(BLUE,"B",20), hit(BLUE,"B",55), hit(BLUE,"UNKNOWN",15), hit(RED,"A",50));
        var id = java.util.UUID.randomUUID();
        var date = java.time.LocalDate.of(2026, 12, 16);
        rows.forEach(row -> counter.add(id, date, row, row.team() == BLUE));
        var metrics = counter.metrics();
        assertEquals(1, metrics.wars());
        assertEquals(90, metrics.points());
        assertEquals(50, metrics.pointsConceded());
        assertEquals(1, metrics.cleanups());
        assertEquals(1, metrics.failedFullAttacks());
        assertEquals(1, metrics.unknown());
        assertEquals("50.00", metrics.successPercent().toPlainString());
    }

    @Test void tracksEachSideAndAliasesInReverseOrder() {
        var rows = calculate(true, hit(RED,"B",24), hit(RED,"alt",15), hit(BLUE,"B",60), hit(RED,"B",15));
        assertEquals(List.of(SUCCESS_CLEANUP, FAIL_CLEANUP, FAIL_FULL_ATTACK, FAIL_FULL_ATTACK),
                rows.stream().map(Attack::outcome).toList());
        assertEquals(54, rows.getFirst().estimate().cyclePoints());
        assertFalse(rows.getFirst().estimate().needsReview());
        assertEquals(72, rows.get(2).estimate().thresholdPoints());
    }

    @Test void isolatesUnknownAndIncompleteRows() {
        var rows = calculate(false, hit(BLUE,"UNKNOWN",45), hit(BLUE,"UNKNOWN",35),
                hit(BLUE,"B",40), hit(BLUE,"B",null), hit(BLUE,"B",32));
        assertEquals(List.of(UNKNOWN, UNKNOWN, FAIL_FULL_ATTACK, UNKNOWN, SUCCESS_CLEANUP),
                rows.stream().map(Attack::outcome).toList());
    }

    @Test void resetsAfterVictoryOrMissingKill() {
        var rows = calculate(false, hit(RED,"B",30), hit(RED,"B",50), hit(RED,"B",48));
        assertTrue(rows.get(1).estimate().needsReview());
        assertEquals(50, rows.get(1).estimate().cyclePoints());
        assertEquals(SUCCESS_ONE_SHOT, rows.get(2).outcome());
    }

    @Test void manualFlagsOverridePointsAndResetPendingHits() {
        var manual = new Attack("A", 3, "B", RED, null, null, null, null, true, false);
        var rows = calculate(false, hit(RED,"B",20), manual, hit(RED,"B",29));
        assertEquals(3, rows.get(1).estimate().cyclePoints());
        assertEquals(SUCCESS_ONE_SHOT, rows.get(1).outcome());
        assertEquals(FAIL_FULL_ATTACK, rows.get(2).outcome());
    }

    @Test void preservesZeroAndRoundsThresholdBeforeAverage() {
        var rows = AttackOutcomeCalculator.calculate(List.of(hit(RED,"B",0), hit(RED,"B",57)), 25, 30, false, Map.of());
        assertEquals(SUCCESS_CLEANUP, rows.getLast().outcome());
        assertEquals(57, rows.getLast().estimate().thresholdPoints());
    }
}

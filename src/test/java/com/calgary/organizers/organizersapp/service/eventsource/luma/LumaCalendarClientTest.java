package com.calgary.organizers.organizersapp.service.eventsource.luma;

import static org.assertj.core.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

class LumaCalendarClientTest {

    private final LumaCalendarClient client = new LumaCalendarClient(new ObjectMapper());
    private static final String FEED =
        """
        BEGIN:VCALENDAR
        VERSION:2.0
        PRODID:-//Luma//Test//EN
        BEGIN:VEVENT
        UID:evt-test@events.lu.ma
        DTSTART:20261201T170000Z
        SUMMARY:Calgary tech\\, together
        DESCRIPTION:A long description with a\\nnew line and a
         folded continuation.
        LOCATION:https://luma.com/event/evt-test
        STATUS:CONFIRMED
        END:VEVENT
        BEGIN:VEVENT
        UID:evt-cancelled@events.lu.ma
        STATUS:CANCELLED
        END:VEVENT
        END:VCALENDAR
        """;

    @Test
    void readsDatesFoldedTextRsvpLinksAndCancellations() {
        var snapshot = client.parseFeed(FEED, "luma:calgary", "Calgary Tech");
        assertThat(snapshot.events()).hasSize(1);
        var event = snapshot.events().get(0);
        assertThat(event.getEvent_date().toInstant()).isEqualTo(Instant.parse("2026-12-01T17:00:00Z"));
        assertThat(event.getEventTitle()).isEqualTo("Calgary tech, together");
        assertThat(event.getEvent_description()).contains("\nnew line", "afolded continuation");
        assertThat(event.getEvent_url()).isEqualTo("https://luma.com/event/evt-test");
        assertThat(event.getEvent_location()).isEqualTo("See event page for location");
        assertThat(snapshot.cancelledIds()).containsExactly("evt-cancelled@events.lu.ma");
    }

    @Test
    void validatesCalendarLinksAndRejectsOtherHostsAndPaths() {
        assertThat(LumaCalendarClient.organizerId("https://lu.ma/calgarytechthursday/?k=c")).isEqualTo("luma:calgarytechthursday");
        for (String url : new String[] {
            "https://luma.com.evil.test/calendar",
            "https://example.com/calendar",
            "file:///calendar",
            "https://luma.com/event/evt-test",
            "https://luma.com:8443/calendar",
            "https://user@luma.com/calendar",
        }) {
            assertThatThrownBy(() -> LumaCalendarClient.organizerId(url)).isInstanceOf(
                org.springframework.web.server.ResponseStatusException.class
            );
        }
    }

    @Test
    void rejectsTruncatedFeedsAndMissingEventDetails() {
        assertThatThrownBy(() -> client.parseFeed(FEED.replace("END:VCALENDAR", ""), "luma:calgary", "Calgary")).isInstanceOf(
            RuntimeException.class
        );
        assertThatThrownBy(() -> client.parseFeed(FEED.replace("DTSTART:20261201T170000Z", ""), "luma:calgary", "Calgary")).isInstanceOf(
            RuntimeException.class
        );
        assertThatThrownBy(() ->
            client.parseFeed(FEED.replace("https://luma.com/event/evt-test", "javascript:alert(1)"), "luma:calgary", "Calgary")
        ).isInstanceOf(RuntimeException.class);
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "LUMA_LIVE_TEST", matches = "true")
    void readsARealPublicCalendarWithoutAnApiKey() {
        var snapshot = client.fetch("luma:calgarytechthursday");
        assertThat(snapshot.name()).isEqualTo("Calgary Tech Thursday");
        assertThat(snapshot.organizerId()).startsWith("luma:cal-");
        assertThat(new LumaCalendarClient(new ObjectMapper()).fetch(snapshot.organizerId()).organizerId()).isEqualTo(
            snapshot.organizerId()
        );
        assertThat(snapshot.events()).isNotEmpty().allSatisfy(event -> assertThat(event.getEvent_url()).startsWith("https://"));
    }
}

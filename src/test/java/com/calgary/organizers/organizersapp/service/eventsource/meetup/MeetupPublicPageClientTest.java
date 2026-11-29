package com.calgary.organizers.organizersapp.service.eventsource.meetup;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.calgary.organizers.organizersapp.domain.Event;
import com.calgary.organizers.organizersapp.service.EventService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.Test;

class MeetupPublicPageClientTest {

    private final MeetupPublicPageClient client = new MeetupPublicPageClient(new ObjectMapper());

    private Event event(String id) {
        Event event = new Event();
        event.setEventId(id);
        return event;
    }

    @Test
    void parsesDownloadedPublicPageWhenProvided() throws Exception {
        String path = System.getProperty("meetup.publicPageFixture");
        org.junit.jupiter.api.Assumptions.assumeTrue(path != null);
        var snapshot = client.parse(java.nio.file.Files.readString(java.nio.file.Path.of(path)), "software-developers-collective");
        assertThat(snapshot.events()).isNotEmpty();
        if (Boolean.getBoolean("meetup.liveSmokeTest")) {
            assertThat(client.fetch("software-developers-collective").events()).isNotEmpty();
            assertThat(client.fetch("software-developers-of-calgary").events()).isNotEmpty();
        }
        assertThat(snapshot.validationData().at("/data/groupByUrlname/city").asText()).isEqualTo("Calgary");
        assertThat(snapshot.validationData().at("/data/groupByUrlname/topicCategory/name").asText()).isEqualTo("Technology");
    }

    private String page(String status, boolean privateGroup) {
        return """
        <html><script type="application/json" id="__NEXT_DATA__">
        {"props":{"pageProps":{"__APOLLO_STATE__":{
          "Group:1":{"__typename":"Group","name":"Calgary Coders","urlname":"calgary-coders",
            "isPrivate":%s,"city":"Calgary","topicCategory":{"__ref":"Category:1"},
            "activeTopics":[{"__ref":"Topic:1"}],
            "events({first:30})":{"edges":[{"node":{"__ref":"Event:abc123"}}],"pageInfo":{"hasNextPage":true}}},
          "Event:abc123":{"__typename":"Event","id":"abc123","title":"Code night",
            "dateTime":"2099-12-01T18:00:00-07:00","status":"%s","description":"Bring a project",
            "venue":{"__ref":"Venue:1"}},
          "Event:other":{"__typename":"Event","id":"other","title":"Unrelated recommended event"},
          "Venue:1":{"address":"123 Main Street"},
          "Category:1":{"name":"Technology"},"Topic:1":{"name":"Programming"}
        }}}}
        </script></html>
        """.formatted(privateGroup, status);
    }

    @Test
    void readsOnlyGroupEventsAndResolvesPublicMetadata() {
        var snapshot = client.parse(page("ACTIVE", false), "calgary-coders");
        assertThat(snapshot.events()).hasSize(1);
        var event = snapshot.events().get(0);
        assertThat(event.getEventId()).isEqualTo("abc123");
        assertThat(event.getEvent_location()).isEqualTo("123 Main Street");
        assertThat(event.getEvent_url()).isEqualTo("https://www.meetup.com/calgary-coders/events/abc123/");
        assertThat(snapshot.validationData().at("/data/groupByUrlname/topicCategory/name").asText()).isEqualTo("Technology");
        assertThat(snapshot.validationData().at("/data/groupByUrlname/topics/0/name").asText()).isEqualTo("Programming");
    }

    @Test
    void resolvesRenamedGroupThroughRequestedUrlWithoutChangingOrganizerIdentity() throws Exception {
        String html = page("ACTIVE", false);
        var data = new ObjectMapper().readTree(html.substring(html.indexOf('{'), html.lastIndexOf('}') + 1));
        var cache = (com.fasterxml.jackson.databind.node.ObjectNode) data.at("/props/pageProps/__APOLLO_STATE__");
        cache.putObject("ROOT_QUERY").putObject("groupByUrlname:{\"urlname\":\"old-calgary-coders\"}").put("__ref", "Group:1");
        var snapshot = client.parse("<script id=\"__NEXT_DATA__\">" + data + "</script>", "old-calgary-coders");
        assertThat(snapshot.events()).hasSize(1);
        assertThat(snapshot.events().get(0).getOrganizerId()).isEqualTo("old-calgary-coders");
        assertThat(snapshot.events().get(0).getEvent_url()).contains("/calgary-coders/events/");
    }

    @Test
    void rejectsBlockedPrivateAndMalformedPages() {
        assertThatThrownBy(() -> client.parse("<html>Access denied</html>", "calgary-coders")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> client.parse(page("ACTIVE", true), "calgary-coders")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> client.parse(page("ACTIVE", false), "another-group")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> client.parse(page("ACTIVE", false).replace("Event:abc123\"}", "Event:missing\"}"), "calgary-coders")
        ).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> client.fetch("../find?query=test")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void distinguishesAnEmptyCalendarFromMissingEventData() {
        String empty = page("ACTIVE", false).replace("[{\"node\":{\"__ref\":\"Event:abc123\"}}]", "[]");
        assertThat(client.parse(empty, "calgary-coders").events()).isEmpty();
        assertThatThrownBy(() -> client.parse(empty.replace("events({first:30})", "other"), "calgary-coders")).isInstanceOf(
            IllegalStateException.class
        );
    }

    @Test
    void syncPreservesIdsAndDoesNotDeleteUnseenEvents() {
        var pages = mock(MeetupPublicPageClient.class);
        var events = mock(EventService.class);
        var existing = event("abc123").id(12L);
        var unseen = event("unseen").id(13L);
        when(pages.fetch("calgary-coders")).thenReturn(client.parse(page("ACTIVE", false), "calgary-coders"));
        when(events.getEventsForOrganizerId("calgary-coders")).thenReturn(List.of(existing, unseen));
        new MeetupService(pages, events, List.of()).syncEventsForGroup("calgary-coders");
        verify(events).saveEvents(argThat(saved -> saved.size() == 1 && saved.get(0).getId().equals(12L)));
        verify(events).deleteEvents(List.of());
    }

    @Test
    void removesOnlyExplicitlyCancelledEvents() {
        var pages = mock(MeetupPublicPageClient.class);
        var events = mock(EventService.class);
        var cancelled = event("abc123").id(12L);
        when(pages.fetch("calgary-coders")).thenReturn(client.parse(page("CANCELLED", false), "calgary-coders"));
        when(events.getEventsForOrganizerId("calgary-coders")).thenReturn(List.of(cancelled, event("unseen")));
        new MeetupService(pages, events, List.of()).syncEventsForGroup("calgary-coders");
        verify(events).deleteEvents(List.of(cancelled));
    }

    @Test
    void failedFetchDoesNotWriteToDatabase() {
        var pages = mock(MeetupPublicPageClient.class);
        var events = mock(EventService.class);
        when(pages.fetch("calgary-coders")).thenThrow(new IllegalStateException("Unavailable"));
        assertThatThrownBy(() -> new MeetupService(pages, events, List.of()).syncEventsForGroup("calgary-coders")).isInstanceOf(
            IllegalStateException.class
        );
        verifyNoInteractions(events);
    }
}

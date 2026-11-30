package com.calgary.organizers.organizersapp.service.eventsource.luma;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.calgary.organizers.organizersapp.domain.Event;
import com.calgary.organizers.organizersapp.service.EventService;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class LumaServiceTest {

    @Test
    void upsertsByStableIdAndOnlyDeletesExplicitCancellations() {
        var client = mock(LumaCalendarClient.class);
        var events = mock(EventService.class);
        Event existing = new Event().id(10L);
        existing.setEventId("same");
        Event absent = new Event().id(11L);
        absent.setEventId("absent");
        Event cancelled = new Event().id(12L);
        cancelled.setEventId("cancelled");
        Event updated = new Event();
        updated.setEventId("same");
        updated.setEventTitle("Updated title");
        when(client.fetch("luma:calgary")).thenReturn(new LumaCalendarClient.Snapshot("Calgary", List.of(updated), Set.of("cancelled")));
        when(events.getEventsForOrganizerId("luma:calgary")).thenReturn(List.of(existing, absent, cancelled));
        var service = new LumaService(client, events);
        service.syncEventsForGroup("luma:calgary");
        ArgumentCaptor<List<Event>> saved = ArgumentCaptor.forClass(List.class);
        verify(events).saveEvents(saved.capture());
        assertThat(saved.getValue()).hasSize(1);
        assertThat(saved.getValue().get(0).getId()).isEqualTo(10L);
        assertThat(saved.getValue().get(0).getEventTitle()).isEqualTo("Updated title");
        assertThat(updated.getId()).isNull();
        verify(events).deleteEvents(List.of(cancelled));
    }

    @Test
    void leavesExistingEventsUntouchedWhenFetchFails() {
        var client = mock(LumaCalendarClient.class);
        var events = mock(EventService.class);
        when(client.fetch("luma:calgary")).thenThrow(new IllegalStateException("Unavailable"));
        assertThatThrownBy(() -> new LumaService(client, events).syncEventsForGroup("luma:calgary")).isInstanceOf(
            IllegalStateException.class
        );
        verifyNoInteractions(events);
    }
}

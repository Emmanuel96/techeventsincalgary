package com.calgary.organizers.organizersapp.service.eventsource.eventbrite;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.calgary.organizers.organizersapp.domain.Event;
import com.calgary.organizers.organizersapp.service.EventService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestTemplate;

class EventbriteHistoryTest {

    @Test
    void partialFutureFeedDoesNotDeletePastEvents() {
        EventService events = mock(EventService.class);
        var service = spy(new EventbriteService(mock(RestTemplate.class), events, new ObjectMapper()));
        when(events.getEventsForOrganizerId("123")).thenReturn(List.of(new Event().id(1L)));
        doReturn(List.of()).when(service).fetchEvents("123");
        service.syncEventsForGroup("123");
        verify(events, never()).deleteEvents(any());
    }
}

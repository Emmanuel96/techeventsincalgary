package com.calgary.organizers.organizersapp.scheduled;

import static org.mockito.Mockito.*;

import com.calgary.organizers.organizersapp.domain.Group;
import com.calgary.organizers.organizersapp.service.GroupService;
import com.calgary.organizers.organizersapp.service.eventsource.EventSourceServiceFactory;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

class EventSyncJobTest {

    @Test
    void continuesWithOtherGroupsAndPagesAfterAFailedImport() {
        var groups = mock(GroupService.class);
        var sources = mock(EventSourceServiceFactory.class);
        Group unavailable = new Group().id(1L).organizerId("unavailable");
        Group available = new Group().id(2L).organizerId("available");
        Group nextPage = new Group().id(3L).organizerId("next-page");
        when(groups.findAll(PageRequest.of(0, 100))).thenReturn(
            new PageImpl<>(List.of(unavailable, available), PageRequest.of(0, 100), 101)
        );
        when(groups.findAll(PageRequest.of(1, 100))).thenReturn(new PageImpl<>(List.of(nextPage), PageRequest.of(1, 100), 101));
        doThrow(new IllegalStateException("Unavailable public page")).when(sources).syncEventsForGroup(unavailable);
        new EventSyncJob(sources, groups).syncEvents();
        verify(sources).syncEventsForGroup(available);
        verify(sources).syncEventsForGroup(nextPage);
    }
}

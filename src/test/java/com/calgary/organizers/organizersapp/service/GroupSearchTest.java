package com.calgary.organizers.organizersapp.service;

import static org.mockito.Mockito.*;

import com.calgary.organizers.organizersapp.repository.GroupRepository;
import com.calgary.organizers.organizersapp.service.eventsource.EventSourceServiceFactory;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;

class GroupSearchTest {

    @Test
    void searchesBothNamesAndHandlesWithPaginationAndTrimsWhitespace() {
        var repository = mock(GroupRepository.class);
        var service = new GroupService(repository, mock(EventService.class), mock(EventSourceServiceFactory.class));
        var page = PageRequest.of(1, 20);
        service.search("  Calgary  ", page);
        verify(repository).findByNameContainingIgnoreCaseOrOrganizerIdContainingIgnoreCase("Calgary", "Calgary", page);
        service.search("   ", page);
        verify(repository).findAll(page);
    }
}

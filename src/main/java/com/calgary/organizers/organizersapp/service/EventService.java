package com.calgary.organizers.organizersapp.service;

import com.calgary.organizers.organizersapp.domain.Event;
import com.calgary.organizers.organizersapp.repository.EventRepository;
import java.util.Collection;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class EventService {

    private final EventRepository eventRepository;

    public EventService(EventRepository eventRepository) {
        this.eventRepository = eventRepository;
    }

    @org.springframework.transaction.annotation.Transactional
    public void attachCommunity(com.calgary.organizers.organizersapp.domain.Group group) {
        eventRepository.attachCommunity(group.getId(), group.getOrganizerId(), group.getEventSource());
        eventRepository.hideDuplicateHistory(
            group.getId(),
            group.getOrganizerId(),
            group.getEventSource(),
            java.time.ZonedDateTime.now(java.time.ZoneOffset.UTC)
        );
    }

    @org.springframework.transaction.annotation.Transactional
    public void archiveUpcoming(Long communityId, String organizerId, com.calgary.organizers.organizersapp.enums.EventSource source) {
        eventRepository.archiveUpcoming(communityId, organizerId, source, java.time.ZonedDateTime.now(java.time.ZoneOffset.UTC));
    }

    public void saveEvents(List<Event> events) {
        eventRepository.saveAll(events);
    }

    public List<Event> getEventsForOrganizerId(String organizerId) {
        return eventRepository.findAllByOrganizerId(organizerId);
    }

    public void deleteEvents(Collection<Event> eventsForRemove) {
        eventRepository.deleteAll(eventsForRemove);
    }
}

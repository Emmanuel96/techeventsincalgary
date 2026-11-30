package com.calgary.organizers.organizersapp.service.eventsource.meetup;

import com.calgary.organizers.organizersapp.domain.Event;
import com.calgary.organizers.organizersapp.domain.Group;
import com.calgary.organizers.organizersapp.enums.EventSource;
import com.calgary.organizers.organizersapp.service.EventService;
import com.calgary.organizers.organizersapp.service.eventsource.EventSourceService;
import com.calgary.organizers.organizersapp.utils.meetup.MeetupDomainValidator;
import java.net.URI;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MeetupService implements EventSourceService {

    private final MeetupPublicPageClient pageClient;
    private final EventService eventService;
    private final List<MeetupDomainValidator> validators;

    public MeetupService(MeetupPublicPageClient pageClient, EventService eventService, List<MeetupDomainValidator> validators) {
        this.pageClient = pageClient;
        this.eventService = eventService;
        this.validators = validators;
    }

    @Override
    public List<Event> fetchEvents(String groupUrlName) {
        return pageClient.fetch(groupUrlName).events();
    }

    @Transactional
    @Override
    public void syncEventsForGroup(String groupName) {
        // Fetch and validate before making any database changes. Public pages are partial snapshots.
        var snapshot = pageClient.fetch(groupName);
        List<Event> oldEvents = eventService.getEventsForOrganizerId(groupName);
        Map<String, Event> existing = new HashMap<>();
        oldEvents.forEach(event -> existing.putIfAbsent(event.getEventId(), event));
        for (Event event : snapshot.events()) {
            Event previous = existing.get(event.getEventId());
            if (previous != null) event.setId(previous.getId());
        }
        eventService.saveEvents(snapshot.events());
        // Never infer cancellation from an event missing from a paginated public page.
        eventService.deleteEvents(oldEvents.stream().filter(event -> snapshot.cancelledIds().contains(event.getEventId())).toList());
    }

    @Override
    public EventSource getEventSource() {
        return EventSource.MEET_UP;
    }

    @Override
    public void verifyOrganizerParameters(String organizerId) {
        var group = pageClient.fetch(organizerId).validationData();
        validators.forEach(validator -> validator.validate(group));
    }

    @Override
    public String getOrganizerIdByUrl(String url) {
        URI uri = URI.create(url);
        if (
            !Set.of("http", "https").contains(uri.getScheme()) ||
            !("www.meetup.com".equalsIgnoreCase(uri.getHost()) || "meetup.com".equalsIgnoreCase(uri.getHost()))
        ) {
            throw new IllegalArgumentException("Expected a Meetup group URL");
        }
        String[] parts = uri.getPath().split("/");
        if (parts.length < 2) throw new IllegalArgumentException("Meetup group URL is missing a group name");
        return MeetupPublicPageClient.validateSlug(parts[1]);
    }

    @Override
    public String canonicalIdentity(String organizerId) {
        String id = pageClient.fetch(organizerId).validationData().at("/data/groupByUrlname/id").asText();
        if (id.isBlank()) throw new IllegalArgumentException("Meetup group identity is unavailable");
        return id;
    }

    @Override
    public Group getOrganizerByOrganizerId(String organizerId) {
        var snapshot = pageClient.fetch(organizerId);
        Group group = new Group();
        group.setEventSource(EventSource.MEET_UP);
        group.setName(snapshot.validationData().at("/data/groupByUrlname/name").asText());
        group.setOrganizerId(organizerId);
        return group;
    }
}

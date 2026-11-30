package com.calgary.organizers.organizersapp.service.eventsource.luma;

import com.calgary.organizers.organizersapp.domain.Event;
import com.calgary.organizers.organizersapp.domain.Group;
import com.calgary.organizers.organizersapp.enums.EventSource;
import com.calgary.organizers.organizersapp.service.EventService;
import com.calgary.organizers.organizersapp.service.eventsource.EventSourceService;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LumaService implements EventSourceService {

    private final LumaCalendarClient client;
    private final EventService eventService;

    public LumaService(LumaCalendarClient client, EventService eventService) {
        this.client = client;
        this.eventService = eventService;
    }

    @Override
    public String canonicalIdentity(String organizerId) {
        return client.fetch(organizerId).organizerId();
    }

    @Override
    public EventSource getEventSource() {
        return EventSource.LUMA;
    }

    @Override
    public List<Event> fetchEvents(String organizerId) {
        return client.fetch(organizerId).events();
    }

    @Override
    public void verifyOrganizerParameters(String organizerId) {
        client.fetch(organizerId);
    }

    @Override
    public String getOrganizerIdByUrl(String url) {
        return LumaCalendarClient.organizerId(url);
    }

    @Override
    public Group getOrganizerByOrganizerId(String organizerId) {
        var snapshot = client.fetch(organizerId);
        Group group = new Group().name(snapshot.name()).organizerId(snapshot.organizerId());
        group.setEventSource(EventSource.LUMA);
        return group;
    }

    @Override
    @Transactional
    public void syncEventsForGroup(String organizerId) {
        var snapshot = client.fetch(organizerId);
        var previous = eventService.getEventsForOrganizerId(organizerId);
        Map<String, Long> ids = new HashMap<>();
        previous.forEach(event -> ids.put(event.getEventId(), event.getId()));
        // Copy cached events so persistence never mutates a reusable feed snapshot.
        List<Event> updates = new ArrayList<>();
        for (Event source : snapshot.events()) {
            Event event = new Event();
            event.setId(ids.get(source.getEventId()));
            event.setEventId(source.getEventId());
            event.setOrganizerId(organizerId);
            event.setEventSource(EventSource.LUMA);
            event.setEventGroupDisplayName(source.getEventGroupDisplayName());
            event.setEventTitle(source.getEventTitle());
            event.setEvent_date(source.getEvent_date());
            event.setEvent_description(source.getEvent_description());
            event.setEvent_location(source.getEvent_location());
            event.setEvent_url(source.getEvent_url());
            event.setDynamic(true);
            updates.add(event);
        }
        eventService.saveEvents(updates);
        // Missing entries are not cancellations: public feeds may be partial.
        eventService.deleteEvents(previous.stream().filter(event -> snapshot.cancelledIds().contains(event.getEventId())).toList());
    }
}

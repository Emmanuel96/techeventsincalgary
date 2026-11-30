package com.calgary.organizers.organizersapp.service.eventsource;

import com.calgary.organizers.organizersapp.domain.Group;
import com.calgary.organizers.organizersapp.enums.EventSource;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
public class EventSourceServiceFactory {

    private final Map<EventSource, EventSourceService> eventSourceServiceMap = new EnumMap<>(EventSource.class);

    private final com.calgary.organizers.organizersapp.service.EventService events;

    private final com.calgary.organizers.organizersapp.repository.GroupRepository groups;

    public EventSourceServiceFactory(
        List<EventSourceService> eventSourceServices,
        com.calgary.organizers.organizersapp.service.EventService events,
        com.calgary.organizers.organizersapp.repository.GroupRepository groups
    ) {
        this.groups = groups;
        this.events = events;
        for (EventSourceService eventSourceService : eventSourceServices) {
            eventSourceServiceMap.put(eventSourceService.getEventSource(), eventSourceService);
        }
    }

    @org.springframework.transaction.annotation.Transactional
    public void syncEventsForGroup(Group requested) {
        Group group = groups.findLockedById(requested.getId()).orElseThrow();
        // Resolve the current source under the same lock used by migrations, not a stale scheduled snapshot.
        if (group.getSourceKeys().stream().noneMatch(key -> key.startsWith(group.getEventSource() + ":id:"))) {
            var keys = identityKeys(group);
            if (groups.findBySourceKeys(keys).stream().allMatch(match -> match.getId().equals(group.getId()))) {
                group.getSourceKeys().addAll(keys);
                groups.saveAndFlush(group);
            }
        }
        eventSourceServiceMap.get(group.getEventSource()).syncEventsForGroup(group.getOrganizerId());
        events.attachCommunity(group);
    }

    public java.util.Set<String> identityKeys(Group group) {
        String canonical = eventSourceServiceMap.get(group.getEventSource()).canonicalIdentity(group.getOrganizerId());
        return java.util.Set.of(
            group.getEventSource() + ":id:" + canonical,
            group.getEventSource() + ":url:" + group.getOrganizerId().toLowerCase(java.util.Locale.ROOT)
        );
    }

    public void verifyOrganizerParameters(Group group) {
        eventSourceServiceMap.get(group.getEventSource()).verifyOrganizerParameters(group.getOrganizerId());
    }

    public String getOrganizerIdByUrl(EventSource eventSource, String url) {
        return eventSourceServiceMap.get(eventSource).getOrganizerIdByUrl(url);
    }

    public Group getOrganizerByOrganizerId(EventSource eventSource, String organizerId) {
        return eventSourceServiceMap.get(eventSource).getOrganizerByOrganizerId(organizerId);
    }
}

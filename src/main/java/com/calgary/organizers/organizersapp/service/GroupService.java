package com.calgary.organizers.organizersapp.service;

import com.calgary.organizers.organizersapp.domain.Event;
import com.calgary.organizers.organizersapp.domain.Group;
import com.calgary.organizers.organizersapp.enums.EventSource;
import com.calgary.organizers.organizersapp.repository.GroupRepository;
import com.calgary.organizers.organizersapp.service.eventsource.EventSourceServiceFactory;
import com.calgary.organizers.organizersapp.web.rest.dto.CheckUrlDto;
import java.net.URI;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Service Implementation for managing {@link com.calgary.organizers.organizersapp.domain.Group}.
 */
@Service
@Transactional
public class GroupService {

    private static final Logger LOG = LoggerFactory.getLogger(GroupService.class);

    private final GroupRepository groupRepository;
    private final EventService eventService;
    private final EventSourceServiceFactory eventSourceServiceFactory;

    public GroupService(GroupRepository groupRepository, EventService eventService, EventSourceServiceFactory eventSourceServiceFactory) {
        this.groupRepository = groupRepository;
        this.eventService = eventService;
        this.eventSourceServiceFactory = eventSourceServiceFactory;
    }

    /**
     * Save a group.
     *
     * @param group the entity to save.
     * @return the persisted entity.
     */
    @Transactional
    public Group save(Group group) {
        LOG.debug("Request to save Group : {}", group);
        if (group.getEventSource() == EventSource.LUMA) group.setOrganizerId(
            eventSourceServiceFactory.getOrganizerByOrganizerId(EventSource.LUMA, group.getOrganizerId()).getOrganizerId()
        );
        eventSourceServiceFactory.verifyOrganizerParameters(group);
        var keys = eventSourceServiceFactory.identityKeys(group);
        assertAvailable(keys, null);
        group.getSourceKeys().clear();
        group.getSourceKeys().addAll(keys);
        Group savedGroup = persist(group);
        eventSourceServiceFactory.syncEventsForGroup(savedGroup);
        return savedGroup;
    }

    /**
     * Update a group.
     *
     * @param group the entity to save.
     * @return the persisted entity.
     */
    public Group update(Group group) {
        LOG.debug("Request to update Group : {}", group);
        if (group.getEventSource() == EventSource.LUMA && group.isMigrationConfirmed()) group.setOrganizerId(
            eventSourceServiceFactory.getOrganizerByOrganizerId(EventSource.LUMA, group.getOrganizerId()).getOrganizerId()
        );
        Group existing = groupRepository.findLockedById(group.getId()).orElseThrow();
        String oldOrganizer = existing.getOrganizerId();
        EventSource oldSource = existing.getEventSource();
        boolean sourceChanged = !java.util.Objects.equals(oldOrganizer, group.getOrganizerId()) || oldSource != group.getEventSource();
        if (sourceChanged) {
            if (!group.isMigrationConfirmed()) throw new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.BAD_REQUEST,
                "Confirm that the replacement source belongs to this same community"
            );
            eventSourceServiceFactory.verifyOrganizerParameters(group);
            var keys = eventSourceServiceFactory.identityKeys(group);
            assertAvailable(keys, existing.getId());
            // Keep the original platform identity reserved, including for legacy communities.
            var oldKeys = java.util.Set.of(oldSource + ":url:" + oldOrganizer.toLowerCase(java.util.Locale.ROOT));
            if (groupRepository.findBySourceKeys(oldKeys).stream().allMatch(match -> match.getId().equals(existing.getId()))) {
                existing.getSourceKeys().addAll(oldKeys);
            }
            eventService.attachCommunity(existing);
            existing.getSourceKeys().addAll(keys);
        }
        existing.setName(group.getName());
        existing.setOrganizerId(group.getOrganizerId());
        existing.setEventSource(group.getEventSource());
        existing.setEventSourceUrl(group.getEventSourceUrl());
        Group saved = persist(existing);
        if (sourceChanged) {
            eventSourceServiceFactory.syncEventsForGroup(saved);
            eventService.archiveUpcoming(saved.getId(), oldOrganizer, oldSource);
        }
        return saved;
    }

    private void assertAvailable(java.util.Set<String> keys, Long ownId) {
        var duplicate = groupRepository
            .findBySourceKeys(keys)
            .stream()
            .filter(match -> !java.util.Objects.equals(match.getId(), ownId))
            .findFirst();
        if (duplicate.isPresent()) throw new org.springframework.web.server.ResponseStatusException(
            org.springframework.http.HttpStatus.CONFLICT,
            "This source already belongs to " + duplicate.orElseThrow().getName() + " (community " + duplicate.orElseThrow().getId() + ")"
        );
    }

    private Group persist(Group group) {
        try {
            return groupRepository.saveAndFlush(group);
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            throw new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.CONFLICT,
                "This source was added by another request. Refresh the communities list before trying again."
            );
        }
    }

    /**
     * Partially update a group.
     *
     * @param group the entity to update partially.
     * @return the persisted entity.
     */
    public Optional<Group> partialUpdate(Group group) {
        LOG.debug("Request to partially update Group : {}", group);

        return groupRepository
            .findLockedById(group.getId())
            .map(existing -> {
                if (
                    (group.getOrganizerId() != null && !group.getOrganizerId().equals(existing.getOrganizerId())) ||
                    (group.getEventSource() != null && group.getEventSource() != existing.getEventSource())
                ) {
                    throw new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.BAD_REQUEST,
                        "Use the confirmed change-source flow to change a community platform"
                    );
                }
                if (group.getName() != null) existing.setName(group.getName());
                return persist(existing);
            });
    }

    /**
     * Get all the groups.
     *
     * @param pageable the pagination information.
     * @return the list of entities.
     */
    @Transactional(readOnly = true)
    public Page<Group> findAll(Pageable pageable) {
        LOG.debug("Request to get all Groups");
        return groupRepository.findAll(pageable);
    }

    @Transactional(readOnly = true)
    public Page<Group> search(String query, Pageable pageable) {
        String term = query == null ? "" : query.trim();
        return term.isEmpty()
            ? findAll(pageable)
            : groupRepository.findByNameContainingIgnoreCaseOrOrganizerIdContainingIgnoreCase(term, term, pageable);
    }

    /**
     * Get one group by id.
     *
     * @param id the id of the entity.
     * @return the entity.
     */
    @Transactional(readOnly = true)
    public Optional<Group> findOne(Long id) {
        LOG.debug("Request to get Group : {}", id);
        return groupRepository.findById(id);
    }

    /**
     * Delete the group by id.
     *
     * @param id the id of the entity.
     */
    public void delete(Long id) {
        LOG.debug("Request to delete Group : {}", id);
        Group group = groupRepository.findById(id).orElseThrow();
        List<Event> eventsOfGroup = eventService.getEventsForOrganizerId(group.getOrganizerId());
        eventService.deleteEvents(eventsOfGroup);
        groupRepository.deleteById(id);
    }

    public Group checkGroup(CheckUrlDto checkUrlDto) {
        URI uri = URI.create(checkUrlDto.url());
        if (uri.getHost() == null || !java.util.Set.of("https", "http").contains(uri.getScheme())) {
            throw new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.BAD_REQUEST,
                "Use a public community URL"
            );
        }
        String host = uri.getHost().toLowerCase();
        EventSource eventSource = EventSource.fromString(host);
        if (!java.util.Set.of(EventSource.MEET_UP, EventSource.EVENTBRITE, EventSource.LUMA).contains(eventSource)) {
            throw new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.BAD_REQUEST,
                "Unsupported event source"
            );
        }
        String organizerId = eventSourceServiceFactory.getOrganizerIdByUrl(eventSource, checkUrlDto.url());
        Group resolved = eventSourceServiceFactory.getOrganizerByOrganizerId(eventSource, organizerId);
        resolved.setEventSourceUrl(checkUrlDto.url());
        var matches = groupRepository.findBySourceKeys(eventSourceServiceFactory.identityKeys(resolved));
        if (!matches.isEmpty()) resolved.setId(matches.get(0).getId());
        return resolved;
    }
}

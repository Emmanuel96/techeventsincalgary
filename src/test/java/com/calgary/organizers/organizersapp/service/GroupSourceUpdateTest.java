package com.calgary.organizers.organizersapp.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.calgary.organizers.organizersapp.domain.*;
import com.calgary.organizers.organizersapp.enums.EventSource;
import com.calgary.organizers.organizersapp.repository.*;
import com.calgary.organizers.organizersapp.service.eventsource.EventSourceServiceFactory;
import jakarta.persistence.EntityManager;
import java.time.ZonedDateTime;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.*;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@DataJpaTest(
    properties = {
        "spring.liquibase.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
    }
)
@ContextConfiguration(classes = GroupSourceUpdateTest.Config.class)
@Import({ GroupService.class, EventService.class })
class GroupSourceUpdateTest {

    @Configuration
    @EntityScan(basePackageClasses = { Group.class, com.calgary.organizers.organizersapp.repository.timezone.DateTimeWrapper.class })
    @EnableJpaRepositories(basePackageClasses = GroupRepository.class)
    static class Config {}

    @Autowired
    GroupRepository groups;

    @Autowired
    EventRepository events;

    @Autowired
    UserRepository users;

    @Autowired
    GroupService service;

    @Autowired
    EventService eventService;

    @Autowired
    EntityManager em;

    @MockBean
    EventSourceServiceFactory sources;

    @BeforeEach
    void configureIdentity() {
        when(sources.identityKeys(any())).thenAnswer(call -> {
            Group group = call.getArgument(0);
            return Set.of(
                group.getEventSource() + ":id:" + group.getOrganizerId(),
                group.getEventSource() + ":url:" + group.getOrganizerId()
            );
        });
        when(sources.getOrganizerByOrganizerId(eq(EventSource.LUMA), anyString())).thenAnswer(call -> {
            Group group = new Group().organizerId(call.getArgument(1));
            group.setEventSource(EventSource.LUMA);
            return group;
        });
    }

    Group existing(String slug) {
        Group group = new Group().name("Calgary Community").organizerId(slug);
        group.setEventSource(EventSource.MEET_UP);
        group.getSourceKeys().add("MEET_UP:url:" + slug);
        return groups.saveAndFlush(group);
    }

    Event event(Group group, int days) {
        Event event = new Event().eventTitle("Event " + days).event_date(ZonedDateTime.now().plusDays(days));
        event.setOrganizerId(group.getOrganizerId());
        event.setEventSource(group.getEventSource());
        return events.saveAndFlush(event);
    }

    Group replacement(Group original, String slug) {
        Group next = new Group().id(original.getId()).name(original.getName()).organizerId(slug);
        next.setEventSource(EventSource.LUMA);
        next.setMigrationConfirmed(true);
        return next;
    }

    @Test
    void preservesHistoryAndFollowersAndReservesBothPlatforms() {
        Group original = existing("old");
        Long id = original.getId();
        Long pastId = event(original, -2).getId();
        Long futureId = event(original, 2).getId();
        User user = new User();
        user.setLogin("migration-user");
        user.setCreatedBy("test");
        user.setPassword("x".repeat(60));
        user.setActivated(true);
        user.getExcludedGroups().add(original);
        Long userId = users.saveAndFlush(user).getId();
        doAnswer(call -> {
            Group current = call.getArgument(0);
            event(current, 3);
            eventService.attachCommunity(current);
            return null;
        })
            .when(sources)
            .syncEventsForGroup(any());
        service.update(replacement(original, "luma:cal-new"));
        em.flush();
        em.clear();
        assertThat(groups.findById(id).orElseThrow().getOrganizerId()).isEqualTo("luma:cal-new");
        assertThat(users.findById(userId).orElseThrow().getExcludedGroups()).extracting(Group::getId).contains(id);
        Event past = events.findById(pastId).orElseThrow();
        assertThat(past.isSuperseded()).isFalse();
        assertThat(past.getCommunityId()).isEqualTo(id);
        assertThat(events.findById(futureId).orElseThrow().isSuperseded()).isTrue();
        assertThat(groups.findBySourceKeys(Set.of("MEET_UP:url:old"))).extracting(Group::getId).containsExactly(id);
        Group duplicate = new Group().name("Duplicate").organizerId("old");
        duplicate.setEventSource(EventSource.MEET_UP);
        assertThatThrownBy(() -> service.save(duplicate)).isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
        assertThat(events.findAll()).filteredOn(event -> id.equals(event.getCommunityId())).hasSize(3);
    }

    @Test
    void requiresConfirmationAndRejectsAnotherCommunitysSource() {
        Group original = existing("first");
        Group other = existing("second");
        Group next = new Group().id(original.getId()).name("First").organizerId(other.getOrganizerId());
        next.setEventSource(EventSource.MEET_UP);
        assertThatThrownBy(() -> service.update(next)).hasMessageContaining("Confirm");
        next.setMigrationConfirmed(true);
        assertThatThrownBy(() -> service.update(next)).hasMessageContaining("already belongs");
        verify(sources, never()).syncEventsForGroup(any());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void failedImportRollsBackSourceAndHistory() {
        Group original = existing("rollback-old");
        Long eventId = event(original, 2).getId();
        doThrow(new IllegalStateException("Unavailable")).when(sources).syncEventsForGroup(any());
        assertThatThrownBy(() -> service.update(replacement(original, "luma:cal-failed"))).isInstanceOf(IllegalStateException.class);
        assertThat(groups.findById(original.getId()).orElseThrow().getOrganizerId()).isEqualTo("rollback-old");
        assertThat(events.findById(eventId).orElseThrow().isSuperseded()).isFalse();
        assertThat(groups.findBySourceKeys(Set.of("LUMA:id:luma:cal-failed"))).isEmpty();
    }

    @Test
    void databaseRejectsConflictingSourceClaims() {
        existing("unique");
        Group collision = new Group().name("Collision").organizerId("another");
        collision.setEventSource(EventSource.MEET_UP);
        collision.getSourceKeys().add("MEET_UP:url:unique");
        assertThatThrownBy(() -> groups.saveAndFlush(collision)).isInstanceOf(
            org.springframework.dao.DataIntegrityViolationException.class
        );
    }
}

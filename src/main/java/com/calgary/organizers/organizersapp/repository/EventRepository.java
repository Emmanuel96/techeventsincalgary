package com.calgary.organizers.organizersapp.repository;

import com.calgary.organizers.organizersapp.domain.Event;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/**
 * Spring Data JPA repository for the Event entity.
 */
@SuppressWarnings("unused")
@Repository
public interface EventRepository extends JpaRepository<Event, Long> {
    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query(
        "update Event e set e.communityId = :communityId where e.organizerId = :organizerId and e.eventSource = :source and (e.communityId is null or e.communityId = :communityId)"
    )
    void attachCommunity(
        @org.springframework.data.repository.query.Param("communityId") Long communityId,
        @org.springframework.data.repository.query.Param("organizerId") String organizerId,
        @org.springframework.data.repository.query.Param("source") com.calgary.organizers.organizersapp.enums.EventSource source
    );

    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query(
        "update Event e set e.superseded = true where e.communityId = :communityId and e.organizerId = :organizerId and e.eventSource = :source and e.event_date >= :now"
    )
    void archiveUpcoming(
        @org.springframework.data.repository.query.Param("communityId") Long communityId,
        @org.springframework.data.repository.query.Param("organizerId") String organizerId,
        @org.springframework.data.repository.query.Param("source") com.calgary.organizers.organizersapp.enums.EventSource source,
        @org.springframework.data.repository.query.Param("now") java.time.ZonedDateTime now
    );

    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query(
        "update Event e set e.superseded = true where e.communityId = :communityId and e.organizerId = :organizerId and e.eventSource = :source and e.event_date < :now and exists (select prior.id from Event prior where prior.communityId = e.communityId and prior.eventSource <> e.eventSource and prior.superseded = false and prior.event_date = e.event_date and lower(prior.event_title) = lower(e.event_title))"
    )
    void hideDuplicateHistory(
        @org.springframework.data.repository.query.Param("communityId") Long communityId,
        @org.springframework.data.repository.query.Param("organizerId") String organizerId,
        @org.springframework.data.repository.query.Param("source") com.calgary.organizers.organizersapp.enums.EventSource source,
        @org.springframework.data.repository.query.Param("now") java.time.ZonedDateTime now
    );

    List<Event> findAllByOrganizerId(String eventName);
}

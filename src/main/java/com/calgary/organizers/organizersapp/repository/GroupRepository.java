package com.calgary.organizers.organizersapp.repository;

import com.calgary.organizers.organizersapp.domain.Group;
import org.springframework.data.jpa.repository.*;
import org.springframework.stereotype.Repository;

/**
 * Spring Data JPA repository for the Group entity.
 */
@SuppressWarnings("unused")
@Repository
public interface GroupRepository extends JpaRepository<Group, Long> {
    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select g from Group g where g.id = :id")
    java.util.Optional<Group> findLockedById(@org.springframework.data.repository.query.Param("id") Long id);

    @Query("select distinct g from Group g join g.sourceKeys k where k in :keys")
    java.util.List<Group> findBySourceKeys(@org.springframework.data.repository.query.Param("keys") java.util.Set<String> keys);

    java.util.List<Group> findByEventSourceAndOrganizerId(
        com.calgary.organizers.organizersapp.enums.EventSource source,
        String organizerId
    );

    org.springframework.data.domain.Page<Group> findByNameContainingIgnoreCaseOrOrganizerIdContainingIgnoreCase(
        String name,
        String organizerId,
        org.springframework.data.domain.Pageable pageable
    );
}

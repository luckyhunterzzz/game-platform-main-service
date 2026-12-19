package com.gameplatform.mainservice.alliance.repository;

import com.gameplatform.mainservice.alliance.entity.Alliance;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface AllianceRepository extends JpaRepository<Alliance, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Alliance a where a.id = :id")
    Optional<Alliance> lockById(@Param("id") UUID id);

    interface SearchItem {
        UUID getId();
        String getName();
        String getSlug();
        boolean getJoined();
        boolean getPending();
    }

    @Query("""
            select a.id as id, a.name as name, a.slug as slug,
                   case when m.id is null then false else true end as joined,
                   case when r.id is null then false else true end as pending
            from Alliance a
            left join AllianceMember m on m.alliance = a and m.userId = :user
            left join AllianceJoinRequest r on r.allianceId = a.id and r.userId = :user
            where locate(lower(:term), lower(a.name)) > 0 or locate(lower(:term), a.slug) > 0
            order by case when a.slug = lower(:term) then 0 else 1 end, a.slug
            """)
    Slice<SearchItem> search(@Param("user") UUID userId, @Param("term") String term, Pageable page);
}

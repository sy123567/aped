package com.aped.order;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrderIdempotencyRepository extends JpaRepository<OrderIdempotency, Long> {

    Optional<OrderIdempotency> findByUserIdAndEndpointAndIdemKey(String userId, String endpoint, String idemKey);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select o from OrderIdempotency o
             where o.userId = :userId and o.endpoint = :endpoint and o.idemKey = :idemKey
            """)
    Optional<OrderIdempotency> findForUpdate(@Param("userId") String userId,
                                             @Param("endpoint") String endpoint,
                                             @Param("idemKey") String idemKey);

    /** 僵死接管：换新令牌并加代际；旧请求随后无法再凭旧令牌落单。 */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update OrderIdempotency o
               set o.createdAtMs = :now,
                   o.ownerToken = :newToken,
                   o.generation = o.generation + 1
             where o.userId = :userId
               and o.endpoint = :endpoint
               and o.idemKey = :idemKey
               and o.status = 'PROCESSING'
               and o.orderId is null
               and o.createdAtMs = :expectedCreatedAtMs
               and o.generation = :expectedGeneration
            """)
    int takeOverStale(@Param("userId") String userId,
                      @Param("endpoint") String endpoint,
                      @Param("idemKey") String idemKey,
                      @Param("expectedCreatedAtMs") long expectedCreatedAtMs,
                      @Param("expectedGeneration") int expectedGeneration,
                      @Param("newToken") String newToken,
                      @Param("now") long now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            delete from OrderIdempotency o
             where o.userId = :userId
               and o.endpoint = :endpoint
               and o.idemKey = :idemKey
               and o.status = 'PROCESSING'
               and o.orderId is null
               and o.ownerToken = :ownerToken
            """)
    int abortIfOwner(@Param("userId") String userId,
                     @Param("endpoint") String endpoint,
                     @Param("idemKey") String idemKey,
                     @Param("ownerToken") String ownerToken);
}

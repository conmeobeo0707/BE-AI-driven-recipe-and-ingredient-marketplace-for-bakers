package com.manhnv.capstonebakerai.customer.repository;

import com.manhnv.capstonebakerai.customer.entity.CustomerAllergen;
import com.manhnv.capstonebakerai.customer.entity.CustomerAllergenId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface CustomerAllergenRepository extends JpaRepository<CustomerAllergen, CustomerAllergenId> {

    List<CustomerAllergen> findAllByCustomerId(UUID customerId);

    void deleteAllByCustomerId(UUID customerId);

    @Query("SELECT ca.allergenId FROM CustomerAllergen ca, Customer c WHERE c.id = ca.customerId AND c.user.userId = :userId")
    List<UUID> findAllergenIdsByUserId(@Param("userId") UUID userId);
}

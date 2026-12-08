package com.manhnv.capstonebakerai.customer.repository;

import com.manhnv.capstonebakerai.customer.entity.CustomerAllergen;
import com.manhnv.capstonebakerai.customer.entity.CustomerAllergenId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface CustomerAllergenRepository extends JpaRepository<CustomerAllergen, CustomerAllergenId> {

    List<CustomerAllergen> findAllByCustomerId(UUID customerId);

    void deleteAllByCustomerId(UUID customerId);
}

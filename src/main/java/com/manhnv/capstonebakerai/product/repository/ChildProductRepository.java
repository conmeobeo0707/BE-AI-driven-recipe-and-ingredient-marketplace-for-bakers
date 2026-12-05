package com.manhnv.capstonebakerai.product.repository;

import com.manhnv.capstonebakerai.product.entities.ChildProduct;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface ChildProductRepository extends JpaRepository<ChildProduct, UUID> {
    List<ChildProduct> findByParentProductId(UUID parentProductId);
    @Query("select distinct c.parentProductId from ChildProduct c where c.childrenProductId in :ids")
    List<UUID> findParentProductIds(@Param("ids") Collection<UUID> childProductIds);
    void deleteByParentProductId(UUID parentProductId);
}

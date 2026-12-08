package com.manhnv.capstonebakerai.allergen.service;

import com.manhnv.capstonebakerai.allergen.dto.AllergenResponse;
import com.manhnv.capstonebakerai.allergen.dto.SaveAllergenRequest;

import java.util.List;
import java.util.Set;
import java.util.UUID;

public interface AllergenService {

    List<AllergenResponse> getAll();

    List<AllergenResponse> getActiveAllergens();

    AllergenResponse getById(UUID id);

    List<AllergenResponse> getByIds(Set<UUID> ids);

    List<AllergenResponse> getActiveByIds(Set<UUID> ids);

    AllergenResponse create(SaveAllergenRequest request);

    AllergenResponse update(UUID id, SaveAllergenRequest request);

    AllergenResponse setActive(UUID id, boolean active);
}

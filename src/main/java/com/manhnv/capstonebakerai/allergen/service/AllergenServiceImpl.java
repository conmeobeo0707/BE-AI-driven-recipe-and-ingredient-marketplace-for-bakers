package com.manhnv.capstonebakerai.allergen.service;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.common.helper.VietnameseOrder;
import com.manhnv.capstonebakerai.allergen.dto.AllergenResponse;
import com.manhnv.capstonebakerai.allergen.dto.SaveAllergenRequest;
import com.manhnv.capstonebakerai.allergen.entity.Allergen;
import com.manhnv.capstonebakerai.allergen.exception.AllergenErrorCode;
import com.manhnv.capstonebakerai.allergen.repository.AllergenRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AllergenServiceImpl implements AllergenService {

    private final AllergenRepository allergenRepository;

    @Override
    @Transactional(readOnly = true)
    public List<AllergenResponse> getAll() {
        return toResponses(allergenRepository.findAllByOrderByNameAsc());
    }

    @Override
    @Transactional(readOnly = true)
    public List<AllergenResponse> getActiveAllergens() {
        return toResponses(allergenRepository.findAllByActiveTrueOrderByNameAsc());
    }

    @Override
    @Transactional(readOnly = true)
    public AllergenResponse getById(UUID id) {
        return toResponse(findAllergen(id));
    }

    @Override
    @Transactional(readOnly = true)
    public List<AllergenResponse> getByIds(Set<UUID> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return toResponses(allergenRepository.findAllByIdIn(ids));
    }

    @Override
    @Transactional(readOnly = true)
    public List<AllergenResponse> getActiveByIds(Set<UUID> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return toResponses(allergenRepository.findAllByIdInAndActiveTrue(ids));
    }

    @Override
    @Transactional
    public AllergenResponse create(SaveAllergenRequest request) {
        String name = request.name().trim();
        ensureNameAvailable(name);

        Allergen allergen = new Allergen();
        allergen.setName(name);
        allergen.setDescription(normalizeDescription(request.description()));
        allergen.setActive(true);

        return save(allergen);
    }

    @Override
    @Transactional
    public AllergenResponse update(UUID id, SaveAllergenRequest request) {
        Allergen allergen = findAllergen(id);
        String name = request.name().trim();

        if (allergenRepository.existsByNameIgnoreCaseAndIdNot(name, id)) {
            throw new AppException(AllergenErrorCode.ALLERGEN_NAME_ALREADY_EXISTS);
        }

        allergen.setName(name);
        allergen.setDescription(normalizeDescription(request.description()));

        return save(allergen);
    }

    @Override
    @Transactional
    public AllergenResponse setActive(UUID id, boolean active) {
        Allergen allergen = findAllergen(id);
        allergen.setActive(active);
        return save(allergen);
    }

    private Allergen findAllergen(UUID id) {
        return allergenRepository.findById(id)
                .orElseThrow(() -> new AppException(AllergenErrorCode.ALLERGEN_NOT_FOUND));
    }

    private void ensureNameAvailable(String name) {
        if (allergenRepository.existsByNameIgnoreCase(name)) {
            throw new AppException(AllergenErrorCode.ALLERGEN_NAME_ALREADY_EXISTS);
        }
    }

    private AllergenResponse save(Allergen allergen) {
        try {
            return toResponse(allergenRepository.saveAndFlush(allergen));
        } catch (DataIntegrityViolationException exception) {
            throw new AppException(AllergenErrorCode.ALLERGEN_NAME_ALREADY_EXISTS);
        }
    }

    private String normalizeDescription(String description) {
        return description == null || description.isBlank()
                ? null
                : description.trim();
    }

    private List<AllergenResponse> toResponses(List<Allergen> allergens) {
        return allergens.stream()
                .sorted(Comparator.comparing(Allergen::getName, VietnameseOrder.NAME))
                .map(this::toResponse)
                .toList();
    }

    private AllergenResponse toResponse(Allergen allergen) {
        return new AllergenResponse(
                allergen.getId(),
                allergen.getName(),
                allergen.getDescription(),
                allergen.isActive()
        );
    }
}

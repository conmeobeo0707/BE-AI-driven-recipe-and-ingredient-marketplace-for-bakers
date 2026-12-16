package com.manhnv.capstonebakerai.suggestion.service;

import com.manhnv.capstonebakerai.suggestion.dto.IngredientImageRecognitionResponse;
import org.springframework.web.multipart.MultipartFile;

public interface IngredientImageService {

    IngredientImageRecognitionResponse recognize(MultipartFile file);
}

package com.manhnv.capstonebakerai.support.mapper;

import com.manhnv.capstonebakerai.common.helper.VnTime;
import com.manhnv.capstonebakerai.support.dto.response.SupportRequestResponse;
import com.manhnv.capstonebakerai.support.entity.SupportRequest;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring", uses = VnTime.class)
public interface SupportRequestMapper {
    @Mapping(target = "claimedBy", ignore = true)
    SupportRequestResponse toResponse(SupportRequest entity);
}

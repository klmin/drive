package com.stowbase.drive.quota.alert.state.converter;

import com.stowbase.drive.quota.alert.state.dto.UserQuotaAlertStateEvaluateDto;
import com.stowbase.drive.quota.alert.state.entity.UserQuotaAlertState;
import java.time.Instant;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface UserQuotaAlertStateConverter {

    UserQuotaAlertState toUpsertUserQuotaAlertState(
            Integer userSeq,
            Integer lastThresholdPercent,
            Instant registerDate,
            Integer updateUserSeq,
            Instant updateDate);

    UserQuotaAlertStateEvaluateDto toUserQuotaAlertStateEvaluateDto(
            Integer userSeq, Instant occurredDatetime, Integer actorUserSeq);
}

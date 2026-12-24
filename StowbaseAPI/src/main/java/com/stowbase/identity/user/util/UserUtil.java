package com.stowbase.identity.user.util;

import com.stowbase.identity.user.data.UserData;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public class UserUtil {

    public static List<String> extractUserIds(Set<Integer> userSeqSet, List<UserData> userDataList) {
        if (userSeqSet.isEmpty() || userDataList.isEmpty()) {
            return Collections.emptyList();
        }
        return userDataList.stream()
                .filter(u -> userSeqSet.contains(u.getUserSeq()))
                .map(UserData::getUserId)
                .collect(Collectors.toList());
    }
}

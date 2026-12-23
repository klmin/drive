package com.stowbase.resource.data;

import com.stowbase.resource.enums.ResourceType;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class ResourceDeleteParentData {
    
    private Long resourceSeq;
    private String resourceName;
    private ResourceType resourceType;
    private String resourceSaveName;
    private Long sizeByte;
    
    public boolean isFile(){
        return resourceType.isFile();
    }
    
}

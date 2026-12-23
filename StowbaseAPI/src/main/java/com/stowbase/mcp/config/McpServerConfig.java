package com.stowbase.mcp.config;

import com.stowbase.mcp.tool.AdminApiKeyTools;
import com.stowbase.mcp.tool.AdminPendingDeleteUserTools;
import com.stowbase.mcp.tool.AdminTools;
import com.stowbase.mcp.tool.AdminUserTools;
import com.stowbase.mcp.tool.StowbaseFileTools;
import com.stowbase.mcp.tool.StowbaseFolderTools;
import com.stowbase.mcp.tool.StowbaseRecentTools;
import com.stowbase.mcp.tool.StowbaseResourceTools;
import com.stowbase.mcp.tool.StowbaseShareTools;
import com.stowbase.mcp.tool.StowbaseStarredTools;
import com.stowbase.mcp.tool.StowbaseTrashTools;
import com.stowbase.mcp.tool.StowbaseVersionTools;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * @Tool 메서드는 컴포넌트 스캔으로 수집되지 않는다 —
 * ToolCallbackProvider 빈으로 명시 등록해야 tools/list에 노출된다.
 * 툴 클래스가 늘어나면 toolObjects(...)에 나열한다.
 */
@Configuration
public class McpServerConfig {

    @Bean
    public ToolCallbackProvider stowbaseToolCallbackProvider(StowbaseResourceTools stowbaseResourceTools,
                                                          StowbaseRecentTools stowbaseRecentTools,
                                                          StowbaseStarredTools stowbaseStarredTools,
                                                          StowbaseTrashTools stowbaseTrashTools,
                                                          StowbaseShareTools stowbaseShareTools,
                                                          StowbaseFolderTools stowbaseFolderTools,
                                                          StowbaseFileTools stowbaseFileTools,
                                                          StowbaseVersionTools stowbaseVersionTools,
                                                          AdminTools adminTools,
                                                          AdminUserTools adminUserTools,
                                                          AdminPendingDeleteUserTools adminPendingDeleteUserTools,
                                                          AdminApiKeyTools adminApiKeyTools) {
        return MethodToolCallbackProvider.builder()
                .toolObjects(stowbaseResourceTools, stowbaseRecentTools, stowbaseStarredTools, stowbaseTrashTools, stowbaseShareTools, stowbaseFolderTools, stowbaseFileTools, stowbaseVersionTools,
                        adminTools, adminUserTools, adminPendingDeleteUserTools, adminApiKeyTools)
                .build();
    }
}

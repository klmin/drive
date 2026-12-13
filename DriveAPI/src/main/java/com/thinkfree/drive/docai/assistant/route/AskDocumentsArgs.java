package com.thinkfree.drive.docai.assistant.route;

import org.springframework.ai.tool.annotation.ToolParam;

/** askDocuments 도구 인자 */
record AskDocumentsArgs(
        @ToolParam(description = "The user's question rewritten to be understood without the conversation: resolve pronouns and omitted subjects "
                                 + "(그거, 그 파일, it) from earlier turns. Keep the user's language, names, numbers and dates exactly. "
                                 + "If it is already standalone, copy it unchanged.")
        String question
) {
}

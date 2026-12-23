package com.thinkfree.drive.global.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.Paths;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.parameters.RequestBody;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import jakarta.validation.constraints.NotBlank;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.NonNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("RecordNullabilityCustomizer — record DTO 의 nullable·required 표기")
@SuppressWarnings("rawtypes")
class RecordNullabilityCustomizerTest {

    enum Kind {
        FILE,
        FOLDER
    }

    record Child(String name) {}

    record Sample(
            Long seq,
            long size,
            @NonNull String id,
            String name,
            Kind kind,
            Child child,
            List<String> tags,
            @JsonProperty("renamed") String original,
            @JsonInclude(JsonInclude.Include.NON_NULL) String optional,
            @JsonIgnore String hidden) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Sparse(String value) {}

    record SampleRequest(@NotBlank String name, String memo) {}

    record NestedRequest(Child child, List<Child> children) {}

    record QueryRequest(String keyword) {}

    record UploadRequest(String folder) {}

    static class Admin {
        record Same(String adminOnly) {}
    }

    static class User {
        record Same(String userOnly) {}
    }

    record Both(Admin.Same admin, User.Same user) {}

    private final RecordNullabilityCustomizer customizer = new RecordNullabilityCustomizer();

    private Map<String, Schema> resolve(Class<?>... types) {
        ModelConverters converters = new ModelConverters(true);
        converters.addConverter(customizer);
        Map<String, Schema> schemas = new LinkedHashMap<>();
        for (Class<?> type : types) {
            schemas.putAll(converters.readAll(new AnnotatedType(type)));
        }
        return schemas;
    }

    private static Map<String, Schema> properties(Map<String, Schema> schemas, String name) {
        return schemas.get(name).getProperties();
    }

    @Test
    @DisplayName("primitive·@NonNull 이 아닌 컴포넌트는 null 을 허용한다 — $ref 는 anyOf, enum 은 null 값도 넣는다")
    void marksNullable() {
        Map<String, Schema> props = properties(resolve(Sample.class), "Sample");

        assertThat(props.get("seq").getTypes()).containsExactlyInAnyOrder("integer", "null");
        assertThat(props.get("size").getTypes()).containsExactly("integer");
        assertThat(props.get("id").getTypes()).containsExactly("string");
        assertThat(props.get("name").getTypes()).containsExactlyInAnyOrder("string", "null");
        assertThat(props.get("tags").getTypes()).containsExactlyInAnyOrder("array", "null");
        assertThat(props.get("renamed").getTypes()).containsExactlyInAnyOrder("string", "null");

        assertThat(props.get("kind").getEnum()).containsExactly("FILE", "FOLDER", null);

        Schema child = props.get("child");
        assertThat(child.get$ref()).isNull();
        assertThat((List<Schema>) child.getAnyOf())
                .extracting(Schema::get$ref)
                .containsExactly("#/components/schemas/Child", null);
        assertThat(((Schema) child.getAnyOf().get(1)).getTypes()).containsExactly("null");

        // null 이면 키가 빠지는 컴포넌트는 손대지 않는다
        assertThat(props.get("optional").getTypes()).containsExactly("string");
        assertThat(props).doesNotContainKey("hidden");
    }

    @Test
    @DisplayName("@NotBlank 등 검증 어노테이션도 null 이 아님으로 본다")
    void validationMeansNonNull() {
        Map<String, Schema> props = properties(resolve(SampleRequest.class), "SampleRequest");

        assertThat(props.get("name").getTypes()).containsExactly("string");
        assertThat(props.get("memo").getTypes()).containsExactlyInAnyOrder("string", "null");
    }

    @Test
    @DisplayName("같은 스키마에 nullable 을 다시 적용해도 감싸기·null 추가가 겹치지 않는다")
    void idempotent() {
        Map<String, Schema> props = properties(resolve(Sample.class), "Sample");

        for (String name : List.of("child", "kind", "seq")) {
            RecordNullabilityCustomizer.nullable(props.get(name));
        }

        assertThat(props.get("child").getAnyOf()).hasSize(2);
        assertThat(props.get("kind").getEnum()).containsExactly("FILE", "FOLDER", null);
        assertThat(props.get("seq").getTypes()).containsExactlyInAnyOrder("integer", "null");
    }

    @Test
    @DisplayName("단순 이름이 같아 한 스키마로 합쳐진 record 를 알려 준다")
    void reportsDuplicateSchemaNames() {
        resolve(Both.class, Sample.class);

        assertThat(customizer.duplicateSchemaNames())
                .containsOnlyKeys("Same")
                .extractingByKey("Same")
                .satisfies(records -> assertThat(records).containsExactlyInAnyOrder(Admin.Same.class, User.Same.class));
    }

    @Test
    @DisplayName("응답에서만 쓰는 record 는 항상 오는 컴포넌트를 required 로, 요청에서 닿는 record 는 그대로 둔다. 전달용 확장 값은 남기지 않는다")
    void requiredOnlyForResponses() {
        OpenAPI openApi = new OpenAPI()
                .components(new Components().schemas(resolve(Sample.class, Sparse.class, SampleRequest.class)))
                .paths(new Paths()
                        .addPathItem(
                                "/samples",
                                new PathItem()
                                        .post(new Operation()
                                                .requestBody(new RequestBody().content(json("SampleRequest")))
                                                .responses(new ApiResponses()
                                                        .addApiResponse(
                                                                "200", new ApiResponse().content(json("Sample"))))))
                        .addPathItem(
                                "/sparse",
                                new PathItem()
                                        .get(new Operation()
                                                .responses(new ApiResponses()
                                                        .addApiResponse(
                                                                "200", new ApiResponse().content(json("Sparse")))))));

        customizer.customise(openApi);

        Map<String, Schema> schemas = openApi.getComponents().getSchemas();
        assertThat((List<String>) schemas.get("Sample").getRequired())
                .containsExactlyInAnyOrder("seq", "size", "id", "name", "kind", "child", "tags", "renamed");
        assertThat((List<String>) schemas.get("Child").getRequired()).containsExactly("name");
        assertThat(schemas.get("Sparse").getRequired()).isNull();
        assertThat((List<String>) schemas.get("SampleRequest").getRequired())
                .containsExactly("name"); // @NotBlank 가 붙인 것만
        schemas.values().forEach(schema -> assertThat(schema.getExtensions()).isNull());
    }

    @Test
    @DisplayName("파라미터 $ref·multipart 인라인 속성·요청 안의 중첩 record(anyOf·items)도 요청 쪽으로 보고 required 를 붙이지 않는다")
    void requestSideReachesNestedSchemas() {
        Schema multipart = new Schema<>()
                .addProperty("meta", new Schema<>().$ref("UploadRequest"))
                .addProperty("file", new Schema<>().type("string").format("binary"));
        OpenAPI openApi = new OpenAPI()
                .components(
                        new Components().schemas(resolve(NestedRequest.class, QueryRequest.class, UploadRequest.class)))
                .paths(new Paths()
                        .addPathItem(
                                "/nested",
                                new PathItem()
                                        .post(new Operation()
                                                .requestBody(new RequestBody().content(json("NestedRequest")))))
                        .addPathItem(
                                "/query",
                                new PathItem()
                                        .get(new Operation()
                                                .addParametersItem(new Parameter()
                                                        .in("query")
                                                        .name("request")
                                                        .schema(new Schema<>().$ref("QueryRequest")))))
                        .addPathItem(
                                "/upload",
                                new PathItem()
                                        .post(new Operation()
                                                .requestBody(new RequestBody()
                                                        .content(new Content()
                                                                .addMediaType(
                                                                        "multipart/form-data",
                                                                        new MediaType().schema(multipart)))))));

        customizer.customise(openApi);

        Map<String, Schema> schemas = openApi.getComponents().getSchemas();
        assertThat(properties(schemas, "NestedRequest").get("child").getAnyOf()).hasSize(2); // anyOf 로 감싼 $ref 를 따라간다
        for (String name : List.of("NestedRequest", "Child", "QueryRequest", "UploadRequest")) {
            assertThat(schemas.get(name).getRequired()).as(name).isNull();
            assertThat(schemas.get(name).getExtensions()).as(name).isNull();
        }
    }

    private static Operation response(String schemaName) {
        return new Operation()
                .responses(new ApiResponses().addApiResponse("200", new ApiResponse().content(json(schemaName))));
    }

    private static Content json(String schemaName) {
        return new Content().addMediaType("application/json", new MediaType().schema(new Schema<>().$ref(schemaName)));
    }
}

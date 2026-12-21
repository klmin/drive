package com.thinkfree.drive.global.config;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverter;
import io.swagger.v3.core.converter.ModelConverterContext;
import io.swagger.v3.core.util.Json;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.lang.annotation.Annotation;
import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import org.jspecify.annotations.NonNull;
import org.springdoc.core.customizers.GlobalOpenApiCustomizer;
import org.springframework.stereotype.Component;

/**
 * record DTO 가 실제로 주고받는 모양을 문서에 표기한다. Jackson 은 record 의 null 컴포넌트도 {@code "key": null} 로 쓰므로
 * 응답에서 record 필드는 "항상 오고, 값은 null 일 수 있다".
 * <ul>
 *   <li><b>nullable</b>({@link ModelConverter}): 컴포넌트가 아래 어느 것도 아니면 {@code type: [T, "null"]}({@code $ref} 는
 *       {@code anyOf: [$ref, null]})로 표기한다 — primitive, JSpecify {@link NonNull}, {@code @NotNull}·{@code @NotBlank}·{@code @NotEmpty}.
 *       기본이 nullable 이라 프론트가 null 처리를 빠뜨리면 타입 오류로 드러난다. 절대 null 이 아닌 필드는 {@code @NonNull} 로 좁힌다.</li>
 *   <li><b>required</b>({@link GlobalOpenApiCustomizer}): 응답에서만 쓰는 record 스키마의 컴포넌트를 모두 required 로 표기한다.
 *       요청 본문·파라미터에서 닿는 스키마는 빠진 키도 받으므로 표기하지 않는다(기존 {@code @Schema(requiredMode)}·{@code @NotNull} 은 그대로).
 *       어느 쪽에 쓰이는지는 문서를 다 조립한 뒤에야 알 수 있어, 변환기가 대상 이름을 확장 값({@value #ALWAYS_PRESENT})으로 남기고
 *       여기서 읽은 뒤 지운다.</li>
 *   <li>단순 이름이 같은 record 가 둘 이상이면 springdoc 은 한 스키마만 남기고, 어느 쪽이 남는지는 해석 순서에 달렸다. 그러면 남은 스키마의
 *       required 가 다른 record 의 응답과 어긋나므로 {@code @Schema(name = ...)} 로 이름을 나눈다. 변환기가 이름별로 해석한 record 를
 *       모아 두고({@link #duplicateSchemaNames()}), {@code OpenApiExportTest} 가 충돌이 없는지 검사한다.</li>
 * </ul>
 * {@code @JsonInclude(NON_NULL 등)} 로 null 이면 키가 빠지는 컴포넌트, 문서에 없는 컴포넌트({@code @JsonIgnore})는 건드리지 않는다.
 * class DTO(Lombok)·{@code ApiResponse}(NON_NULL)는 대상이 아니다.
 */
@Component
public class RecordNullabilityCustomizer implements ModelConverter, GlobalOpenApiCustomizer {

    /** 변환기 → 커스터마이저로 넘기는 "항상 오는 컴포넌트" 이름 목록. 최종 문서에는 남지 않는다 */
    static final String ALWAYS_PRESENT = "x-drive-record-components";

    private static final String NULL = "null";
    private static final String SCHEMA_REF_PREFIX = "#/components/schemas/";
    private static final List<Class<? extends Annotation>> NON_NULL =
            List.of(NonNull.class, NotNull.class, NotBlank.class, NotEmpty.class);

    /** 스키마 이름 → 그 이름으로 해석된 record. 둘 이상이면 이름 충돌이다 */
    private final Map<String, Set<Class<?>>> recordsBySchemaName = new ConcurrentHashMap<>();

    // ---- ModelConverter: 스키마를 만들 때 record 컴포넌트 정보로 nullable 을 표기한다

    @Override
    @SuppressWarnings("rawtypes")
    public Schema resolve(AnnotatedType type, ModelConverterContext context, Iterator<ModelConverter> chain) {
        Schema resolved = chain.hasNext() ? chain.next().resolve(type, context, chain) : null;
        Class<?> raw = type.getType() == null
                ? null
                : Json.mapper().constructType(type.getType()).getRawClass();
        if (resolved == null || raw == null || !raw.isRecord()) {
            return resolved;
        }
        String name = resolved.get$ref() == null
                ? resolved.getName()
                : resolved.get$ref().substring(SCHEMA_REF_PREFIX.length());
        Schema model = resolved.get$ref() == null
                ? resolved
                : context.getDefinedModels().get(name);
        if (model == null || model.getProperties() == null) {
            return resolved;
        }
        if (name != null) {
            recordsBySchemaName
                    .computeIfAbsent(name, key -> ConcurrentHashMap.newKeySet())
                    .add(raw);
        }
        if (model.getExtensions() == null || !model.getExtensions().containsKey(ALWAYS_PRESENT)) {
            model.addExtension(ALWAYS_PRESENT, markNullable(model, raw));
        }
        return resolved;
    }

    /**
     * 단순 이름이 같아 한 스키마로 합쳐졌는데 모양(컴포넌트 이름·타입)이 다른 record — 비어 있어야 한다.
     * 모양이 같으면 어느 쪽이 남아도 문서가 같으므로 세지 않는다.
     */
    public Map<String, Set<Class<?>>> duplicateSchemaNames() {
        Map<String, Set<Class<?>>> duplicates = new TreeMap<>();
        recordsBySchemaName.forEach((name, records) -> {
            if (records.stream()
                            .map(RecordNullabilityCustomizer::shape)
                            .distinct()
                            .count()
                    > 1) {
                duplicates.put(name, Set.copyOf(records));
            }
        });
        return duplicates;
    }

    private static List<String> shape(Class<?> record) {
        return Stream.of(record.getRecordComponents())
                .map(component ->
                        component.getName() + ":" + component.getGenericType().getTypeName())
                .toList();
    }

    /** nullable 을 표기하고 항상 오는 컴포넌트 이름을 돌려준다 */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static List<String> markNullable(Schema model, Class<?> record) {
        Map<String, Schema> properties = model.getProperties();
        List<String> alwaysPresent = new ArrayList<>();
        for (RecordComponent component : record.getRecordComponents()) {
            String name = propertyName(component);
            Schema property = properties.get(name);
            if (property == null || omitsNull(record, component)) {
                continue;
            }
            alwaysPresent.add(name);
            if (!component.getType().isPrimitive() && !isNonNull(component)) {
                properties.put(name, nullable(property));
            }
        }
        return alwaysPresent;
    }

    /** 이미 null 을 허용하면 그대로 둔다 — 같은 타입이 여러 번 해석돼도 결과가 같다 */
    @SuppressWarnings({"rawtypes", "unchecked"})
    static Schema nullable(Schema property) {
        if (property.get$ref() != null) {
            // $ref 의 형제로 type 을 둘 수 없으므로 anyOf 로 감싼다. 설명·제목 등은 바깥 스키마에 남긴다
            Schema ref = new Schema().$ref(property.get$ref());
            property.set$ref(null);
            property.setAnyOf(List.of(ref, new Schema().types(new HashSet<>(Set.of(NULL)))));
            return property;
        }
        Set<String> types = property.getTypes();
        if (types == null || types.isEmpty() || types.contains(NULL)) {
            return property; // 타입이 없는 값(Object)은 이미 null 을 포함한다
        }
        property.addType(NULL);
        if (property.getEnum() != null && !property.getEnum().contains(null)) {
            property.getEnum().add(null); // enum 이 있으면 null 도 허용 값이어야 한다
        }
        return property;
    }

    private static String propertyName(RecordComponent component) {
        JsonProperty renamed = annotation(component, JsonProperty.class);
        return renamed == null || renamed.value().isEmpty() ? component.getName() : renamed.value();
    }

    private static boolean omitsNull(Class<?> record, RecordComponent component) {
        JsonInclude include = annotation(component, JsonInclude.class);
        if (include == null) {
            include = record.getAnnotation(JsonInclude.class);
        }
        return include != null
                && include.value() != JsonInclude.Include.ALWAYS
                && include.value() != JsonInclude.Include.USE_DEFAULTS;
    }

    private static boolean isNonNull(RecordComponent component) {
        return NON_NULL.stream()
                .anyMatch(type ->
                        component.getAnnotatedType().isAnnotationPresent(type) || annotation(component, type) != null);
    }

    /** 컴포넌트에 단 어노테이션은 대상(@Target)에 따라 접근자·필드로 옮겨지므로 셋을 다 본다 */
    private static <A extends Annotation> A annotation(RecordComponent component, Class<A> type) {
        Stream<AnnotatedElement> elements = Stream.of(component, component.getAccessor(), field(component));
        return elements.filter(Objects::nonNull)
                .map(element -> element.getAnnotation(type))
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null);
    }

    private static AnnotatedElement field(RecordComponent component) {
        try {
            return component.getDeclaringRecord().getDeclaredField(component.getName());
        } catch (NoSuchFieldException e) {
            return null;
        }
    }

    // ---- GlobalOpenApiCustomizer: 응답 전용 record 스키마에 required 를 표기한다

    @Override
    @SuppressWarnings({"rawtypes", "unchecked"})
    public void customise(OpenAPI openApi) {
        if (openApi.getComponents() == null || openApi.getComponents().getSchemas() == null) {
            return;
        }
        Map<String, Schema> schemas = openApi.getComponents().getSchemas();
        Set<String> requestSide = requestSide(openApi, schemas);
        schemas.forEach((name, schema) -> {
            if (schema.getExtensions() == null
                    || !(schema.getExtensions().remove(ALWAYS_PRESENT) instanceof List<?> alwaysPresent)) {
                return;
            }
            if (schema.getExtensions().isEmpty()) {
                schema.setExtensions(null);
            }
            if (!requestSide.contains(name)) {
                alwaysPresent.stream()
                        .map(String::valueOf)
                        .filter(component -> schema.getRequired() == null
                                || !schema.getRequired().contains(component))
                        .forEach(schema::addRequiredItem);
            }
        });
    }

    /** 요청 본문·파라미터에서 ($ref 를 따라) 닿는 스키마 이름 */
    @SuppressWarnings("rawtypes")
    private static Set<String> requestSide(OpenAPI openApi, Map<String, Schema> schemas) {
        Set<String> names = new HashSet<>();
        if (openApi.getPaths() == null) {
            return names;
        }
        openApi.getPaths()
                .values()
                .forEach(pathItem -> pathItem.readOperations().forEach(operation -> {
                    if (operation.getParameters() != null) {
                        operation.getParameters().forEach(parameter -> collect(parameter.getSchema(), schemas, names));
                    }
                    if (operation.getRequestBody() != null
                            && operation.getRequestBody().getContent() != null) {
                        operation
                                .getRequestBody()
                                .getContent()
                                .values()
                                .forEach(media -> collect(media.getSchema(), schemas, names));
                    }
                }));
        return names;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void collect(Schema schema, Map<String, Schema> schemas, Set<String> names) {
        if (schema == null) {
            return;
        }
        if (schema.get$ref() != null) {
            String name = schema.get$ref().substring(SCHEMA_REF_PREFIX.length());
            if (names.add(name)) {
                collect(schemas.get(name), schemas, names);
            }
            return;
        }
        if (schema.getProperties() != null) {
            schema.getProperties().values().forEach(property -> collect((Schema) property, schemas, names));
        }
        collect(schema.getItems(), schemas, names);
        if (schema.getAdditionalProperties() instanceof Schema additional) {
            collect(additional, schemas, names);
        }
        Stream.of(schema.getAllOf(), schema.getOneOf(), schema.getAnyOf())
                .filter(Objects::nonNull)
                .flatMap(parts -> ((Collection<Schema>) parts).stream())
                .forEach(part -> collect(part, schemas, names));
    }
}

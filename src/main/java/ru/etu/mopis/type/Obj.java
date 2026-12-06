package ru.etu.mopis.type;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Готовый объект предметной области: ссылка на описание класса, значения параметров
 * и направленные именованные связи с другими объектами.
 *
 * <p>Незаданное значение и явный {@code null} неразличимы: оба означают «значение не задано».</p>
 *
 * <p>Связи хранятся отдельно от параметров: {@code links} — словарь «имя связи → список
 * идентификаторов объектов». Обратные связи автоматически не создаются; объект после
 * загрузки неизменяем.</p>
 */
public final class Obj {

    private final String id;
    private final String classId;
    private final Map<String, Object> values;
    private final Map<String, List<String>> links;

    public Obj(String id, String classId, Map<String, Object> values) {
        this(id, classId, values, Map.of());
    }

    public Obj(String id, String classId, Map<String, Object> values, Map<String, List<String>> links) {
        this.id = id;
        this.classId = classId;
        this.values = Collections.unmodifiableMap(new LinkedHashMap<>(values));
        this.links = freeze(links);
    }

    public String id() {
        return id;
    }

    public String classId() {
        return classId;
    }

    public Map<String, Object> values() {
        return values;
    }

    /** Все именованные связи объекта (неизменяемые списки идентификаторов). */
    public Map<String, List<String>> links() {
        return links;
    }

    /**
     * Идентификаторы объектов по имени связи. Отсутствующее имя эквивалентно пустому
     * списку: возвращается неизменяемый пустой список.
     */
    public List<String> targets(String linkName) {
        List<String> targetIds = linkName == null ? null : links.get(linkName);
        return targetIds == null ? List.of() : targetIds;
    }

    /** Есть ли у объекта непустая связь с указанным именем. */
    public boolean hasLink(String linkName) {
        return !targets(linkName).isEmpty();
    }

    /** Значение параметра или {@code null}, если значение не задано. */
    public Object value(String paramId) {
        return values.get(paramId);
    }

    public Optional<Object> valueOptional(String paramId) {
        return Optional.ofNullable(values.get(paramId));
    }

    private static Map<String, List<String>> freeze(Map<String, List<String>> source) {
        if (source == null || source.isEmpty()) {
            return Map.of();
        }
        Map<String, List<String>> frozen = new LinkedHashMap<>();
        source.forEach((name, targets) -> {
            // Дубликаты удаляются с сохранением первого вхождения; null → пустой список.
            Set<String> unique = new LinkedHashSet<>();
            if (targets != null) {
                for (String target : targets) {
                    if (target != null) {
                        unique.add(target);
                    }
                }
            }
            frozen.put(name, List.copyOf(new ArrayList<>(unique)));
        });
        return Collections.unmodifiableMap(frozen);
    }

    @Override
    public String toString() {
        return "Obj[" + id + ":" + classId + "]";
    }
}

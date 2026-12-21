package run.halo.links.support;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.Objects;
import run.halo.app.extension.ListOptions;
import run.halo.app.extension.index.query.Condition;

/**
 * Evaluates the subset of Halo index conditions used by link visibility queries in tests.
 */
public final class QueryConditionEvaluator {

    private QueryConditionEvaluator() {
    }

    public static boolean matches(ListOptions options, Object entity) {
        var fieldSelector = options.getFieldSelector();
        if (fieldSelector == null) {
            return true;
        }
        if (!(fieldSelector.query() instanceof Condition condition)) {
            throw new IllegalArgumentException("Unsupported query: " + fieldSelector.query());
        }
        return matchesCondition(condition, entity);
    }

    private static boolean matchesCondition(Condition condition, Object entity) {
        return switch (condition.getClass().getSimpleName()) {
            case "AndCondition" ->
                matchesCondition(read(condition, "left"), entity)
                    && matchesCondition(read(condition, "right"), entity);
            case "OrCondition" ->
                matchesCondition(read(condition, "left"), entity)
                    || matchesCondition(read(condition, "right"), entity);
            case "NotCondition" -> !matchesCondition(read(condition, "condition"), entity);
            case "EqualCondition" -> Objects.equals(
                value(entity, read(condition, "indexName")),
                read(condition, "key"));
            case "NotEqualCondition" -> {
                var actual = value(entity, read(condition, "indexName"));
                yield actual != null && !Objects.equals(actual, read(condition, "key"));
            }
            case "InCondition" -> {
                var actual = value(entity, read(condition, "indexName"));
                Collection<?> keys = read(condition, "keys");
                yield actual != null && keys.contains(actual);
            }
            case "NotInCondition" -> {
                var actual = value(entity, read(condition, "indexName"));
                Collection<?> keys = read(condition, "keys");
                yield actual != null && !keys.contains(actual);
            }
            case "IsNullCondition" -> value(entity, read(condition, "indexName")) == null;
            case "IsNotNullCondition" -> value(entity, read(condition, "indexName")) != null;
            case "EmptyCondition", "AllCondition" -> true;
            case "NoneCondition" -> false;
            default -> throw new IllegalArgumentException(
                "Unsupported condition: " + condition.getClass().getName());
        };
    }

    private static Object value(Object entity, String indexName) {
        Object current = entity;
        for (String property : indexName.split("\\.")) {
            if (current == null) {
                return null;
            }
            current = readProperty(current, property);
        }
        return current;
    }

    private static Object readProperty(Object target, String property) {
        var getterName = "get" + Character.toUpperCase(property.charAt(0))
            + property.substring(1);
        try {
            Method getter = target.getClass().getMethod(getterName);
            return getter.invoke(target);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(
                "Failed to read property " + property + " from " + target, e);
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> T read(Condition condition, String fieldName) {
        try {
            Field field = condition.getClass().getDeclaredField(fieldName);
            field.setAccessible(true);
            return (T) field.get(condition);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(
                "Failed to read " + fieldName + " from " + condition, e);
        }
    }
}

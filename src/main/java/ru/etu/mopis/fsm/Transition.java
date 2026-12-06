package ru.etu.mopis.fsm;

import java.util.List;

import ru.etu.mopis.expr.Always;
import ru.etu.mopis.expr.Expression;

/**
 * Переход шаблона по пользовательскому действию: исходное состояние, действие,
 * целевое состояние, условие в ДНФ и исходящие события.
 */
public final class Transition extends TransitionRule {

    private final String actionId;

    public Transition(String sourceId, String actionId, String targetId, Expression condition) {
        this(sourceId, actionId, targetId, condition, List.of());
    }

    public Transition(String sourceId, String actionId, String targetId, Expression condition,
                      List<EmitSpec> emissions) {
        super(sourceId, targetId, condition == null ? new Always() : condition, emissions);
        this.actionId = actionId;
    }

    public String actionId() {
        return actionId;
    }

    @Override
    public String toString() {
        return sourceId() + " --" + actionId + "--> " + targetId() + " if " + condition()
                + (emissions().isEmpty() ? "" : " emit " + emissions());
    }
}

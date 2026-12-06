package ru.etu.mopis.fsm;

import ru.etu.mopis.expr.EvalContext;
import ru.etu.mopis.expr.Expression;
import ru.etu.mopis.type.Obj;

import java.util.List;

/**
 * Общий контракт двух видов переходов: исходное состояние, целевое состояние,
 * условие в ДНФ и список исходящих событий {@code emit}.
 *
 * <p>Условие компилируется один раз при загрузке; при команде только вычисляется.</p>
 */
public abstract sealed class TransitionRule permits Transition, EventTransition {

    private final String sourceId;
    private final String targetId;
    private final Expression condition;
    private final List<EmitSpec> emissions;

    protected TransitionRule(String sourceId, String targetId, Expression condition, List<EmitSpec> emissions) {
        this.sourceId = sourceId;
        this.targetId = targetId;
        this.condition = condition;
        this.emissions = emissions == null ? List.of() : List.copyOf(emissions);
    }

    public String sourceId() {
        return sourceId;
    }

    public String targetId() {
        return targetId;
    }

    public Expression condition() {
        return condition;
    }

    public List<EmitSpec> emissions() {
        return emissions;
    }

    public boolean isApplicable(Obj obj, EvalContext ctx) {
        return condition.eval(obj, ctx);
    }
}

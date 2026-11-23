package pssgen.expr;

import java.math.BigInteger;

import pssgen.inst.PSSInst;
import pssgen.model.PSSArrayModel;
import pssgen.model.PSSDataTypeModel;
import pssgen.model.PSSFloatTypeModel;
import pssgen.model.PSSListModel;
import pssgen.model.PSSMapModel;
import pssgen.model.PSSModel;
import pssgen.model.PSSSetModel;
import pssgen.util.PSSException;
import pssgen.value.PSSIntVal;
import pssgen.value.PSSVal;

/**
 * The evaluation of an expression under PSS 3.1 Section 8.7: as a self-determined
 * expression, as the source of an assignment-like context (Section 8.7.2), and the
 * shared steps of the operator nodes, which evaluate their operands at the type of
 * the expression (Section 8.7.1, Table 22).
 */
public final class PSSTyped {

	private PSSTyped() {
	}

	/**
	 * e as a self-determined expression: evaluated at its own type.
	 *
	 * @param e     an expression
	 * @param scope the instance e is evaluated in
	 * @return the value
	 */
	public static PSSVal value(PSSExpression e, PSSInst scope) {
		return e.evalAt(scope, e.selfType(scope));
	}

	/**
	 * e as the source of an assignment-like context whose target has the type target
	 * (PSS 3.1 Section 8.7.2): a target wider than e propagates its bit size into e, and
	 * the signedness stays that of e. A value list literal with a list, array or set
	 * target and a map literal with a map target type each element, key and value
	 * against the element, key and value type of the target (PSS 3.1 Sections 4.8.2,
	 * 4.8.3). The value is not converted to the target type: the store does that.
	 *
	 * @param e      the source
	 * @param scope  the instance e is evaluated in
	 * @param target the type of the target, or null when it has none
	 * @return the value
	 */
	public static PSSVal assign(PSSExpression e, PSSInst scope, PSSModel target) {
		PSSModel t = resolved(target);
		if (e.getClass() == PSSAggregateExpression.class) {
			PSSModel elem = elementType(t);
			if (elem != null)
				return ((PSSAggregateExpression) e).evalAt(scope, elem);
		}
		if (e.getClass() == PSSMapExpression.class && t instanceof PSSMapModel)
			return ((PSSMapExpression) e).evalAt(scope, ((PSSMapModel) t).getKeyType(), ((PSSMapModel) t).getValueType());
		return e.evalAt(scope, e.selfType(scope).assignTo(PSSExprType.forModel(t)));
	}

	/**
	 * The value v of an expression of type from, as an operand of type to (PSS 3.1
	 * Section 8.7.1, see PSSTypedArith.extend). A value that is not an integer, or a
	 * type that is not an integer type, leaves v as it is.
	 *
	 * @param v    the value
	 * @param from the type of the expression
	 * @param to   the type at which the expression is evaluated
	 * @return the value
	 */
	public static PSSVal convert(PSSVal v, PSSExprType from, PSSExprType to) {
		if (from.isInt() && to.isInt() && v instanceof PSSIntVal)
			return PSSTypedArith.extend(v.toBigInteger(), from, to);
		return v;
	}

	/**
	 * The element type of a list, array or set type, null for any other type. A named
	 * type is resolved first.
	 */
	static PSSModel elementType(PSSModel t) {
		t = resolved(t);
		if (t instanceof PSSListModel)
			return ((PSSListModel) t).getElementTypeModel();
		if (t instanceof PSSArrayModel)
			return ((PSSArrayModel) t).getElementTypeModel();
		if (t instanceof PSSSetModel)
			return ((PSSSetModel) t).getElementTypeModel();
		return null;
	}

	/**
	 * t, or the type a named type t denotes; null when the name does not resolve and for
	 * a floating-point type, which is not resolved (see PSSFloatTypeModel).
	 */
	static PSSModel resolved(PSSModel t) {
		if (!(t instanceof PSSDataTypeModel))
			return t;
		if (t instanceof PSSFloatTypeModel)
			return null;
		try {
			return ((PSSDataTypeModel) t).resolve();
		} catch (PSSException e) {
			return null;
		}
	}

	/**
	 * An arithmetic or bitwise node at p: both operands at p, the left first, then op at
	 * p. A node whose type is not an integer type, or a p that is not one, evaluates as
	 * eval does.
	 */
	static PSSVal arith(PSSExpression node, PSSExpression left, PSSExpression right, PSSTypedArith.Op op,
			PSSInst scope, PSSExprType p) {
		if (!p.isInt() || !node.selfType(scope).isInt())
			return node.eval(scope);
		PSSVal l = left.evalAt(scope, p);
		PSSVal r = right.evalAt(scope, p);
		return PSSTypedArith.apply(op, l, r, p);
	}

	/**
	 * A shift node at p: the left operand at p, then the amount as a self-determined
	 * expression (PSS 3.1 Table 22). An amount whose value is not an integer value (a
	 * Boolean, a string) is taken by toInt, as eval takes every amount, so it is the
	 * error of eval. A node whose type is not an integer type, or a p that is not one,
	 * evaluates as eval does.
	 */
	static PSSVal shift(PSSExpression node, PSSExpression left, PSSExpression right, boolean to_left, PSSInst scope,
			PSSExprType p) {
		if (!p.isInt() || !node.selfType(scope).isInt())
			return node.eval(scope);
		PSSVal l = left.evalAt(scope, p);
		PSSVal amount = value(right, scope);
		BigInteger n = amount instanceof PSSIntVal ? amount.toBigInteger() : BigInteger.valueOf(amount.toInt());
		return to_left ? PSSTypedArith.shiftLeft(l, n, p) : PSSTypedArith.shiftRight(l, n, p);
	}

	/**
	 * A relational node: both operands at the larger type of the two, the left first,
	 * then compared (PSS 3.1 Table 22). When that type is not an integer type, the node
	 * evaluates as eval does.
	 */
	static PSSVal relation(PSSExpression node, PSSExpression left, PSSExpression right, PSSTypedArith.Rel rel,
			PSSInst scope) {
		PSSExprType p = PSSExprType.larger(left.selfType(scope), right.selfType(scope));
		if (!p.isInt())
			return node.eval(scope);
		PSSVal l = left.evalAt(scope, p);
		PSSVal r = right.evalAt(scope, p);
		return PSSTypedArith.compare(rel, l, r, p);
	}
}

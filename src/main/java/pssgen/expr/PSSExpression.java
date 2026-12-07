package pssgen.expr;

import java.util.ArrayList;

import pssgen.inst.PSSComponentRefInst;
import pssgen.inst.PSSEnumInst;
import pssgen.inst.PSSInst;
import pssgen.model.PSSDataTypeModel;
import pssgen.model.PSSEnumModel;
import pssgen.model.PSSModel;
import pssgen.solver.PSSDomainMap;
import pssgen.util.PSSMessage;
import pssgen.util.PSSRun;
import pssgen.value.PSSIntVal;
import pssgen.value.PSSStringVal;
import pssgen.value.PSSVal;

public class PSSExpression {

	/**
	 * The count of low bits of the value of this node that the context of its next
	 * evaluation reads; set and taken by PSSTyped.evalReading and PSSTyped.readBits.
	 */
	transient int m_read_bits = PSSTyped.ALL_BITS;

	/**
	 * With -warn_int_overflow, the value the last evaluation of this operator node has on
	 * integers of unlimited size, when that differs from the value given; else null. Set
	 * by the nodes PSSTyped.unbounded names, read right after the evaluation.
	 */
	transient java.math.BigInteger m_unbounded;

	public PSSExpression() {
	}

	/**
	 * Returns {@code true} if this instance is random variable.
	 * Warning user if both sides of constraint expression are not random variables.
	 *
	 * @return {@code true} if this instance is random variable
	 */
	public boolean isRandomable (PSSInst var) {
		PSSMessage.Fatal(getClass().getSimpleName() + ".isRandomable() is not implemented");
		return false;
	}

	/**
	 * Override left expression.
	 * CAUTION: this API carries potential risks. Ensure you understand the implications before use.
	 * 
	 * @param left
	 * @return void
	 */
	public void setLeftExpression (PSSExpression left) {
		PSSMessage.Fatal(getClass().getSimpleName() + ".setLeftExpression() is not implemented");
	}

	/**
	 * Infers the domains of variables that satisfy this expression.
	 *
	 * @param var
	 * @return domains successfully inferred
	 */
	public PSSDomainMap deduceDomain(PSSInst var) {
		PSSMessage.Fatal(getClass().getSimpleName() + ".deduceDomain() is not implemented");
		return null;
	}

	/**
	 * Evaluates this expression.
	 *
	 * @param var
	 * @return the evaluation result
	 */
	public PSSVal eval(PSSInst var) {
		PSSMessage.Fatal(getClass().getSimpleName() + ".eval() is not implemented");
		return null;
	}

	/**
	 * The type of this expression as a self-determined expression (PSS 3.1 Section
	 * 8.7.1, Tables 21 and 22). It is decided from the expression and the declarations:
	 * it reads no value of an instance and evaluates no operand, subscript, argument or
	 * call. The one thing it evaluates is a bound of a part-select that is built of
	 * literals, the operators PSSLiterals.only lists and static constants (see
	 * PSSDeclaredTypes.constantBound), which reads no field; a static constant that has no
	 * value yet in the run takes it from its initializer, as on any first read. A kind of
	 * expression that does not override this has NONE.
	 *
	 * @param scope the instance the expression is evaluated in; a path or call has
	 *              NONE when it is null
	 * @return the type
	 */
	public PSSExprType selfType(PSSInst scope) {
		return PSSExprType.NONE;
	}

	/**
	 * Evaluates this expression at the type p of its context (PSS 3.1 Section 8.7.1). A
	 * leaf (literal, path, call) is its value converted to p as an operand of its type
	 * (PSSTyped.convert: the value eval gives, unless it is an integer and both types are
	 * integer types). Every other override states how it evaluates its operands and, if
	 * it ever evaluates as eval does instead, when: see PSSTyped.arith (arithmetic and
	 * bitwise operators), PSSTyped.shift, PSSTyped.relation,
	 * PSSEqualExpression.equalityAt, the unary '-' and '~', PSSInExpression.evalAt and
	 * PSSCastExpression.evalAt, and the logical operators and the value list and map
	 * literals, which never do. A kind of expression that does not override this
	 * evaluates as eval does.
	 *
	 * @param scope the instance the expression is evaluated in
	 * @param p     the type of the expression in its context, NONE for none
	 * @return the value
	 */
	public PSSVal evalAt(PSSInst scope, PSSExprType p) {
		return eval(scope);
	}

	/**
	 * The declared type of the value of this expression, when it is a path or a call:
	 * found through the declarations without evaluating a subscript, an argument or a
	 * call (see PSSMemberPathElemExpression.declaredType).
	 *
	 * @param scope the instance the expression is evaluated in, or null
	 * @return the type, or null when this is no path or call, or the type is not found
	 */
	PSSModel declaredType(PSSInst scope) {
		return null;
	}

	/**
	 * Returns all instances from left to right (if exist) expression.
	 *
	 * @param var
	 * @return all instances of the expression, or {@code null} if the expression
	 *         is not a variable
	 */
	public ArrayList<PSSInst> getInsts(PSSInst var) {
		var ret = new ArrayList<PSSInst>();
		return ret;
	}

	/**
	 * Returns the instance of this expression.
	 *
	 * @param var
	 * @return the instance of this expression, or {@code null} if this expression
	 *         is not a variable
	 */
	public PSSInst getInst(PSSInst var) {
		return null;
	}

	/**
	 * Returns the name, when this expression is one name without qualifier, path, index,
	 * call or select.
	 *
	 * @return the name, or null
	 */
	public String bareName() {
		return null;
	}

	/**
	 * Returns the field this expression reads, when the path has no index, call or
	 * select, so that resolving it has no side effect.
	 *
	 * @param var the instance the expression is evaluated in
	 * @return the field, or null
	 */
	public PSSInst plainInst(PSSInst var) {
		return null;
	}

	/**
	 * The bounds {msb, lsb} of the part-select that this expression takes of the field
	 * getInst gives, evaluated with the current values; null for an expression without a
	 * part-select.
	 *
	 * @param var the instance the expression is evaluated in
	 * @return the bounds, or null
	 */
	public int[] partSelect(PSSInst var) {
		return null;
	}

	/**
	 * Returns the field this expression names, when it is a path without a call or bit
	 * slice; the indexes on the path are evaluated with the current values. A path with a
	 * call is left out: its value is a temporary, not a field, and calling it again could
	 * change what the first call read.
	 *
	 * @param var the instance the expression is evaluated in
	 * @return the field, or null
	 */
	public PSSInst fieldInst(PSSInst var) {
		return null;
	}

	/**
	 * Returns the built-in field comp of an action that this expression reads, when it
	 * is a path that ends in comp, such as {@code comp}, {@code this.comp} or
	 * {@code h.comp}, without an index, a call or a bit slice: its static type is the
	 * component type of that action (PSS 3.1 Section 9.1.5). Any other expression is
	 * not resolved, so it calls no function a second time.
	 *
	 * @param var the instance the expression is evaluated in
	 * @return the comp field, or null
	 */
	public PSSComponentRefInst compOperand(PSSInst var) {
		return null;
	}

	/**
	 * The location of this expression in the source, as the prefix "file:line:col: " of
	 * a message, or empty when none is recorded.
	 *
	 * @return the location
	 */
	public String where() {
		return "";
	}

	/**
	 * PSS 3.1 Section 18.3 a): in an expression whose expected type is an enum type, a
	 * name is first searched among the items of that type. Returns the item's value as
	 * an expression when e is a bare name and expected is an enum field with an item of
	 * that name; else e.
	 *
	 * @param e        an expression
	 * @param expected the field whose type is the expected type of e, or null
	 * @param run      the run e is evaluated in, or null
	 * @return the expression to evaluate for e
	 */
	public static PSSExpression expecting(PSSExpression e, PSSInst expected, PSSRun run) {
		String name = e.bareName();
		if (name != null && expected instanceof PSSEnumInst) {
			PSSVal item = ((PSSEnumInst) expected).itemValue(name, run);
			if (item != null)
				return new PSSPrimaryExpression(item);
		}
		return e;
	}

	/**
	 * As {@link #expecting(PSSExpression, PSSInst, PSSRun)}, in the run of expected.
	 */
	public static PSSExpression expecting(PSSExpression e, PSSInst expected) {
		return expecting(e, expected, expected == null ? null : expected.runOrNull());
	}

	/**
	 * As {@link #expecting(PSSExpression, PSSInst)}, where the expected type is type.
	 *
	 * @param e    an expression
	 * @param type the expected type of e, or null
	 * @param run  the run e is evaluated in, or null
	 * @return the expression to evaluate for e
	 */
	public static PSSExpression expecting(PSSExpression e, PSSModel type, PSSRun run) {
		String name = e.bareName();
		if (name == null)
			return e;
		if (type instanceof PSSDataTypeModel)
			type = ((PSSDataTypeModel) type).resolve();
		if (type instanceof PSSEnumModel && ((PSSEnumModel) type).hasEnumItem(name)) {
			((PSSEnumModel) type).checkReferenced(name, run);
			return new PSSPrimaryExpression(new PSSIntVal(((PSSEnumModel) type).getEnumItemValue(name)));
		}
		return e;
	}

	/**
	 * As {@link #expecting(PSSExpression, PSSInst)}, where the expected type is the type
	 * of the field that other reads.
	 */
	public static PSSExpression expecting(PSSExpression e, PSSExpression other, PSSInst var) {
		if (e.bareName() == null)
			return e;
		PSSRun run = var.runOrNull();
		PSSInst expected = run == null ? other.plainInst(var) : run.probing(() -> other.plainInst(var));
		return expecting(e, expected, run);
	}

	/**
	 * Returns the text representation of this expression.
	 *
	 * @return the text representation of this expression
	 */
	public String getText() {
		return "";
	}

	@Override
	public int hashCode() {
		return getText().hashCode();
	}

	/** Returns this expression as a comparison 'left op right', or null when it is not one. */
	public PSSRelation relation() {
		return null;
	}

	/**
	 * PSS 3.1 Section 13.1.5: a constraint is satisfied if its expression evaluates to
	 * true. Returns the comparison that is true exactly when this expression is, for an
	 * expression that is no comparison itself and has one, or null.
	 *
	 * @param scope the instance the paths of this expression are resolved from
	 */
	public PSSExpression asComparison(PSSInst scope) {
		return null;
	}

	/**
	 * The text of an expression for a message that quotes the input: as getText(), but a
	 * string literal is in double quotes, as it is written.
	 *
	 * @param e an expression
	 * @return its text
	 */
	public static String writtenText(PSSExpression e) {
		if (e instanceof PSSPrimaryExpression && ((PSSPrimaryExpression) e).m_val instanceof PSSStringVal)
			return "\"" + e.getText() + "\"";
		return e.getText();
	}
}

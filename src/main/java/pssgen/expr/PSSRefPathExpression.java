package pssgen.expr;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;

import pssgen.inst.PSSActionInst;
import pssgen.inst.PSSBoolInst;
import pssgen.inst.PSSComponentRefInst;
import pssgen.inst.PSSEnumInst;
import pssgen.inst.PSSFlowRefInst;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSIntInst;
import pssgen.inst.PSSScope;
import pssgen.model.PSSModel;
import pssgen.solver.PSSDomainMap;
import pssgen.util.PSSException;
import pssgen.util.PSSMessage;
import pssgen.util.PSSRun;
import pssgen.value.PSSBoolVal;
import pssgen.value.PSSIntVal;
import pssgen.value.PSSVal;

/**
 * A {@code PSSRefPathExpression} is a simple or hierarchical reference.
 */
public class PSSRefPathExpression extends PSSExpression {

	/** the optional type identifier */
	private String m_type_identifier_elems;

	/** the static_ref_path plus an optional hierarchical_id */
	private PSSMemberPathElemExpression m_ref_path;

	/** the optional beginning index of bit slice */
	private PSSExpression m_bit_slice_from = null;

	/** the optional ending index of bit slice */
	private PSSExpression m_bit_slice_to = null;

	/**
	 * Constructs this reference.
	 *
	 * @param type_identifier_elems the optional type identifier
	 * @param ref_path              the static reference path
	 * @param bit_slice_from        the optional beginning index of bit slice
	 * @param bit_slice_to          the optional ending index of bit slice
	 */
	public PSSRefPathExpression(String type_identifier_elems, PSSMemberPathElemExpression ref_path,
			PSSExpression bit_slice_from, PSSExpression bit_slice_to) {
		if (type_identifier_elems != null) {
			// "::" alone stays: it qualifies a member of the global namespace
			if (type_identifier_elems.length() > 2 && type_identifier_elems.endsWith("::"))
				type_identifier_elems = type_identifier_elems.substring(0, type_identifier_elems.length() - 2);
		}
		m_type_identifier_elems = type_identifier_elems;
		m_ref_path = ref_path;
		if (ref_path != null && type_identifier_elems != null && !type_identifier_elems.isEmpty())
			ref_path.setPackageQualified();
		m_bit_slice_from = bit_slice_from;
		m_bit_slice_to = bit_slice_to;
		if (m_bit_slice_from != null ^ m_bit_slice_to != null)
			PSSMessage.Fatal("[" + getClass().getName() + "] bit_slice should have both msb and lsb");
	}

	@Override
	public boolean isRandomable (PSSInst var) {
		return getInst(var).isRandomable();
	}

	@Override
	public ArrayList<PSSInst> getInsts(PSSInst var) {
		var ret = new ArrayList<PSSInst>();
		ret.add(getInst(var));
		return ret;
	}

	/**
	 * A reference to a field of type bool is true exactly when '<field> == true' is. A
	 * reference that calls a function has no such comparison.
	 */
	@Override
	public PSSExpression asComparison(PSSInst scope) {
		if (!(fieldInst(scope) instanceof PSSBoolInst))
			return null;
		return new PSSEqualExpression(this, new PSSPrimaryExpression(PSSBoolVal.TRUE));
	}

	/**
	 * PSS 3.1 Section 13.1.5: a constraint, or an operand of its '&&', that is a reference
	 * of type bool holds when the reference is true. A field is deduced as its
	 * comparison with true. A call that gives a bool gives no domain, and the check of
	 * the draw evaluates it; the call is made here to see what it gives, as the
	 * deduction of '<call> == true' makes it.
	 */
	@Override
	public PSSDomainMap deduceDomain(PSSInst var) {
		PSSExpression comparison = asComparison(var);
		if (comparison != null)
			return comparison.deduceDomain(var);
		if (m_bit_slice_from == null && !m_ref_path.isCallFree() && getInst(var) instanceof PSSBoolInst)
			return null;
		return super.deduceDomain(var);
	}

	/**
	 * The namespace the qualifier names, or null when it names none (see
	 * PSSModel.findQualifier). In an in-line constraint or an action initializer the
	 * qualifier is written in the traversing action, whose scopes it is resolved in (PSS
	 * 3.1 Section 13.1.4).
	 */
	private PSSModel findQualifier(PSSInst var) {
		PSSModel scope = PSSScope.staticScope(var, m_ref_path.getContext()).scopeModel();
		if (scope == null)
			return null;
		return scope.findQualifier(m_type_identifier_elems, m_ref_path.lexicalAt(var));
	}

	/**
	 * The declaration the qualifier names; an error when it names none, as the path
	 * after it is then no member of anything (PSS 3.1 Section 18.3).
	 */
	private PSSModel qualifier(PSSInst var) {
		PSSModel m = findQualifier(var);
		if (m == null)
			PSSMessage.Error("PSSMemberPathElemExpression", where() + qualifierPrefix() + m_ref_path.getText()
					+ " is not defined.");
		return m;
	}

	/** @return whether a type or a package qualifies the path, as in E::A or pkg::C */
	public boolean isTypeQualified() {
		return m_type_identifier_elems != null && !m_type_identifier_elems.isEmpty();
	}

	/** The qualifier as written before the first name, with its trailing '::'; "" for none. */
	private String qualifierPrefix() {
		String q = m_type_identifier_elems;
		return q == null || q.isEmpty() ? "" : q.endsWith("::") ? q : q + "::";
	}

	@Override
	public String bareName() {
		if ((m_type_identifier_elems != null && !m_type_identifier_elems.isEmpty()) || m_bit_slice_from != null)
			return null;
		return m_ref_path.bareName();
	}

	@Override
	public PSSInst plainInst(PSSInst var) {
		if (m_bit_slice_from != null || !m_ref_path.isPlainPath())
			return null;
		return getInst(var);
	}

	@Override
	public PSSInst fieldInst(PSSInst var) {
		if (m_bit_slice_from != null || !m_ref_path.isCallFree())
			return null;
		return getInst(var);
	}

	@Override
	public PSSComponentRefInst compOperand(PSSInst var) {
		if ((m_type_identifier_elems != null && !m_type_identifier_elems.isEmpty()) || m_bit_slice_from != null
				|| !m_ref_path.endsInComp())
			return null;
		PSSInst inst = getInst(var);
		return inst instanceof PSSComponentRefInst && inst.getParent() instanceof PSSActionInst
				? (PSSComponentRefInst) inst : null;
	}

	@Override
	public String where() {
		return m_ref_path.where();
	}

	@Override
	public PSSInst getInst(PSSInst var) {
		PSSInst inst = null;
		if (m_type_identifier_elems != null && !m_type_identifier_elems.equals("")) {
			PSSModel m = qualifier(var);
			inst = m_ref_path.getInst(m, var);
		} else {
			inst = m_ref_path.getInst(var);
		}
		return inst;
	}

	/**
	 * The names of the path, from the first, when it is a plain path: no type qualifier,
	 * slice, index or call.
	 *
	 * @return the names, or null when it is not a plain path
	 */
	public List<String> plainIds() {
		if ((m_type_identifier_elems != null && !m_type_identifier_elems.isEmpty()) || m_bit_slice_from != null
				|| m_ref_path.m_parent != null || !m_ref_path.isPlainPath())
			return null;
		List<String> ids = new ArrayList<String>();
		for (PSSMemberPathElemExpression e = m_ref_path; e != null; e = e.m_child)
			ids.add(e.m_id);
		return ids;
	}

	@Override
	public PSSVal eval(PSSInst var) {
		boolean part_select = m_bit_slice_from != null && m_bit_slice_to != null;
		PSSInst inst = null;
		PSSVal res;
		try {
			if (part_select) {
				inst = getInst(var);
				res = PSSMemberPathElemExpression.valueOf(inst);
			} else {
				res = evalOriVal(var);
			}
		} catch (PSSException e) {
			RuntimeException located = PSSFlowRefInst.usedAsValue(e, where(), getText());
			throw located != null ? located : e;
		}
		if (part_select) {
			int[] part = bounds(var, inst);
			res = res.extract(part[0], part[1], var.run().log());
		}
		return res;
	}

	/**
	 * Makes this path the left-hand side of an assignment '=': the index of its last
	 * element adds a key that a map does not hold (PSS 3.1 Section 7.9.4). A part-select
	 * of the element reads the element, so it adds none.
	 */
	public void addsKey() {
		if (m_bit_slice_from != null)
			return;
		PSSMemberPathElemExpression last = m_ref_path;
		while (last.getChild() != null)
			last = last.getChild();
		last.setAddsKey();
	}

	/**
	 * Reports, with -warn_int_overflow, a store of v into the part [msb:lsb] of inst that
	 * keeps kept, as PSSIntInst reports a store into a whole field (see PSSRun.intOverflow):
	 * a store that keeps the value of the expression on integers of unlimited size (see
	 * PSSIntVal.withUnbounded) is not reported.
	 */
	private static void reportPartNarrowed(PSSInst inst, int msb, int lsb, PSSVal val, BigInteger kept) {
		PSSRun run = inst.runOrNull();
		if (run == null || !run.warnsIntOverflow() || val instanceof PSSIntVal && kept.equals(((PSSIntVal) val).unbounded()))
			return;
		BigInteger v = val.toBigInteger();
		String target = "'" + inst.getWarningPath() + "[" + msb + ":" + lsb + "]' (bit[" + (msb - lsb + 1) + "])";
		run.intOverflow("store " + target, "the store into " + target + " keeps " + kept + " of the value " + v);
	}

	public void assign (PSSInst var, PSSVal val) {
		PSSInst inst = getInst(var);

		if (val instanceof PSSIntVal || val instanceof PSSBoolVal) {
			if (m_bit_slice_from != null && m_bit_slice_to != null) {
				int[] part = bounds(var, inst);
				int msb = part[0];
				int lsb = part[1];

				PSSVal ori_val = evalOriVal(var);
				PSSVal invert_mask = new PSSIntVal(ori_val.extract(msb, lsb, var.run().log()).toBigInteger(), msb + 1, false);
				invert_mask = invert_mask.LeftShift(lsb);
				ori_val = ori_val.BitwiseXor(invert_mask);

				BigInteger kept = val.extract(msb-lsb,0, var.run().log()).toBigInteger();
				if (val instanceof PSSIntVal && !kept.equals(val.toBigInteger()))
					reportPartNarrowed(inst, msb, lsb, val, kept);
				PSSVal new_val = new PSSIntVal(kept, msb + 1, false);
				new_val = new_val.LeftShift(lsb);
				ori_val = ori_val.BitwiseOr(new_val);

				if (inst instanceof PSSIntInst)
					((PSSIntInst) inst).assignBits(ori_val);
				else
					inst.assign(ori_val);
			} else {
				inst.assign(val);
			}
		} else {
			inst.assign(val);
		}
	}

	/**
	 * The path for a message that quotes the input, with string literals in quotes and a
	 * part-select as written, [msb:lsb] (m_bit_slice_to holds the msb).
	 */
	public String writtenText() {
		return qualifierPrefix() + m_ref_path.writtenText(null)
				+ (m_bit_slice_from == null || m_bit_slice_to == null ? ""
						: "[" + writtenText(m_bit_slice_to) + ":" + writtenText(m_bit_slice_from) + "]");
	}

	/**
	 * The instance the first name of this path names, as written, without following a
	 * reference; null for a qualified path or one that starts with a call.
	 *
	 * @param var the instance where the path is used
	 */
	public PSSInst firstInstance(PSSInst var) {
		if (m_type_identifier_elems != null && !m_type_identifier_elems.isEmpty())
			return null;
		return m_ref_path.firstInstance(var);
	}

	@Override
	public String getText() {
		return qualifierPrefix() + m_ref_path.getText()
				+ (m_bit_slice_from == null || m_bit_slice_to == null ? ""
						: "[" + m_bit_slice_to.getText() + ":" + m_bit_slice_from.getText() + "]");
	}

	@Override
	public String toString() {
		return getText();
	}

	private PSSVal evalOriVal (PSSInst var) {
		PSSVal res = null;
		if (m_type_identifier_elems != null && !m_type_identifier_elems.equals("")) {
			PSSModel m = qualifier(var);
			res = m_ref_path.eval(m, var);
		} else {
			res = m_ref_path.eval(var);
		}
		return res;
	}

	public final String getTypeIdentifierElems() {
		return m_type_identifier_elems;
	}

	public final PSSMemberPathElemExpression getRefPath() {
		return m_ref_path;
	}

	public final PSSExpression getBitSliceFrom() {
		return m_bit_slice_from;
	}

	public final PSSExpression getBitSliceTo() {
		return m_bit_slice_to;
	}

	@Override
	public int[] partSelect(PSSInst var) {
		if (m_bit_slice_from == null || m_bit_slice_to == null)
			return null;
		return new int[] { bound(m_bit_slice_to, var), bound(m_bit_slice_from, var) };
	}

	/**
	 * PSS 3.1 Table 21: the declared type of the path (see
	 * PSSMemberPathElemExpression.declaredType); for a part-select, bit[msb-lsb+1] (see
	 * PSSDeclaredTypes.partSelect); NONE for a null scope.
	 */
	@Override
	public PSSExprType selfType(PSSInst scope) {
		if (scope == null)
			return PSSExprType.NONE;
		if (m_bit_slice_from == null)
			return PSSExprType.forModel(declaredType(scope));
		return PSSDeclaredTypes.partSelect(PSSExprType.forModel(pathType(scope)), m_bit_slice_to, m_bit_slice_from,
				scope);
	}

	/** The value of the path converted to p as an operand of its type. */
	@Override
	public PSSVal evalAt(PSSInst scope, PSSExprType p) {
		return PSSTyped.convert(eval(scope), selfType(scope), p);
	}

	/**
	 * The value eval gives for this path, taken from inst, the instance getInst gives for
	 * it, so that the path is not resolved again: the value of inst, a reference followed
	 * (see PSSMemberPathElemExpression.valueOf), with the part-select taken as eval takes
	 * it.
	 *
	 * @param inst the instance getInst gives
	 * @param var  the instance the path is evaluated in
	 * @return the value
	 */
	PSSVal valueOf(PSSInst inst, PSSInst var) {
		PSSVal res = PSSMemberPathElemExpression.valueOf(inst);
		if (m_bit_slice_from != null && m_bit_slice_to != null) {
			int[] part = bounds(var, inst);
			res = res.extract(part[0], part[1], var.run().log());
		}
		return res;
	}

	/**
	 * The bounds {msb, lsb} of the part-select for a read or an assignment of the selected
	 * bits of inst, the instance getInst gives for the path. PSS 3.1 Section 8.6.1: a
	 * part-select accesses no out-of-bounds bit index, so bounds outside the bits of an
	 * integer field are an error. In a constraint a bound may follow from the values the
	 * solver has drawn, so there the draw fails (PSSException.failedDraw).
	 */
	private int[] bounds(PSSInst var, PSSInst inst) {
		int msb = bound(m_bit_slice_to, var);
		int lsb = bound(m_bit_slice_from, var);
		int width = inst instanceof PSSIntInst && !(inst instanceof PSSEnumInst) ? ((PSSIntInst) inst).getWidth()
				: Integer.MAX_VALUE;
		if (lsb < 0 || msb >= width) {
			String msg = where() + "A part-select accesses an out-of-bounds bit index: '" + writtenText()
					+ "' with the bits " + msb + " to " + lsb + "; the field has the bits 0 to " + (width - 1);
			if (m_ref_path.inConstraint())
				throw PSSException.failedDraw("PSS 3.1 Section 8.6.1", msg, System.currentTimeMillis());
			PSSMessage.Error("PSS 3.1 Section 8.6.1", msg);
		}
		return new int[] { msb, lsb };
	}

	/**
	 * A bound of the part-select, as a Java int: outside a constraint, evaluated as a
	 * self-determined expression (PSS 3.1 Section 8.7.1); in a constraint, which is solved
	 * over unbounded integers (docs/SUPPORT.md), as eval evaluates it. PSS 3.1 Section
	 * 8.6.1 compares the bounds and has them select bit positions, so a bound whose value
	 * is no integer, such as a Boolean or a string, is an error; no draw changes the type
	 * of a bound, so in a constraint it stops the run as well.
	 */
	private int bound(PSSExpression b, PSSInst var) {
		if (m_ref_path.inConstraint())
			return position(b, b.eval(var));
		return position(b, PSSTyped.value(b, var));
	}

	/** The value v of the bound b as a Java int; the error of bound when v is no integer. */
	private int position(PSSExpression b, PSSVal v) {
		if (!(v instanceof PSSIntVal))
			PSSMessage.Error("PSS 3.1 Section 8.6.1", where() + "The bound '" + writtenText(b) + "' of the part-select '"
					+ writtenText() + "' is not an integer");
		return v.toInt();
	}

	/** The declared type of the path; null for a part-select. */
	@Override
	PSSModel declaredType(PSSInst scope) {
		return m_bit_slice_from == null ? pathType(scope, false) : null;
	}

	/** The expected type the path gives another operand; null for a part-select. */
	@Override
	PSSModel expectedType(PSSInst scope) {
		return m_bit_slice_from == null ? pathType(scope, true) : null;
	}

	/**
	 * The declared type of the path without its part-select. The qualifier is found as
	 * eval finds it; a qualifier that names nothing qualifies nothing, as in eval.
	 */
	private PSSModel pathType(PSSInst scope) {
		return pathType(scope, false);
	}

	/**
	 * As pathType(scope); with expected, the type an enum field or item the path names
	 * gives another operand (see PSSMemberPathElemExpression.declaredType).
	 */
	private PSSModel pathType(PSSInst scope, boolean expected) {
		if (scope == null)
			return null;
		PSSModel pkg = null;
		if (m_type_identifier_elems != null && !m_type_identifier_elems.equals("")) {
			if (scope.scopeModel() == null)
				return null;
			try {
				pkg = pssgen.inst.PSSStaticConstInst.unevaluated(() -> findQualifier(scope));
			} catch (PSSException e) {
				return null;
			}
		}
		return m_ref_path.declaredType(pkg, scope, expected);
	}

	/**
	 * The type of this part-select as the target of an assignment executed in scope (PSS
	 * 3.1 Table 23): where the path has an integer type and both bounds are built of
	 * literals, operators and plain paths (see PSSDeclaredTypes.plainBound), the bounds
	 * are evaluated here, msb first, as the store evaluates them (see bound), each cut to
	 * a Java int (its low 32 bits) as the store cuts it, and the type is bit[msb-lsb+1]
	 * (see PSSDeclaredTypes.partSelectTarget). An error in a bound is not caught: it stops
	 * the assignment before its source is evaluated. NONE, with no bound evaluated, for a
	 * null scope, a path of another type and a bound that plainBound rejects. The type of
	 * the path without the part-select is found as selfType finds it.
	 */
	PSSExprType partSelectTargetType(PSSInst scope) {
		PSSExprType path = scope == null ? PSSExprType.NONE : PSSExprType.forModel(pathType(scope));
		if (!path.isInt() || !PSSDeclaredTypes.plainBound(m_bit_slice_to)
				|| !PSSDeclaredTypes.plainBound(m_bit_slice_from))
			return PSSExprType.NONE;
		int msb = bound(m_bit_slice_to, scope);
		int lsb = bound(m_bit_slice_from, scope);
		return PSSDeclaredTypes.partSelectTarget(path, msb, lsb);
	}
}

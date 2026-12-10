package pssgen.solver;

import java.math.BigInteger;
import java.util.*;
import java.util.function.Predicate;

import pssgen.expr.PSSExpression;
import pssgen.expr.PSSLinear;
import pssgen.expr.PSSMemberPathElemExpression;
import pssgen.inst.PSSArrayInst;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSIntInst;
import pssgen.inst.PSSListInst;
import pssgen.util.PSSMessage;
import pssgen.value.PSSIntVal;
import pssgen.value.PSSVal;

/**
 * PSS 3.1 Section 13.1.10: the values of the attributes named in braces, or of the
 * elements of one array or list (or of a slice of it), are pairwise different. A draw
 * that breaks the constraint is rejected; PSSPropagator narrows the domains of its
 * operands (see operands).
 */
public class PSSUniqueConstraint extends PSSConstraint {
	ArrayList<PSSMemberPathElemExpression> m_id_list;

	/** the array or list of the form without braces; null in the form with braces */
	private PSSMemberPathElemExpression m_collection;

	/** the left and the right index of the slice of m_collection, each null when not written */
	private PSSExpression m_from;
	private PSSExpression m_to;

	/**
	 * The location of the operand, as "file:line:col: " or empty, and its text without
	 * white space, for the messages of the form without braces. Not part of the model.
	 */
	private transient String m_operand_where;
	private transient String m_source;

	public PSSUniqueConstraint() {
		m_id_list = new ArrayList<PSSMemberPathElemExpression>();
	}

	@Override
	public boolean callFree() {
		for (PSSMemberPathElemExpression p : m_id_list) {
			if (!callFree(p))
				return false;
		}
		return callFree(m_collection) && callFree(m_from) && callFree(m_to);
	}

	/**
	 * The form without braces: the elements of collection with an index from from to to
	 * have unique values.
	 *
	 * @param collection the path of the array or list
	 * @param from       the left index of the slice, or null
	 * @param to         the right index of the slice, or null
	 * @param where      the location of the operand, as "file:line:col: ", or empty
	 * @param source     the text of the operand, slice included, without white space
	 */
	public PSSUniqueConstraint(PSSMemberPathElemExpression collection, PSSExpression from, PSSExpression to,
			String where, String source) {
		this();
		m_collection = collection;
		m_from = from;
		m_to = to;
		m_operand_where = where;
		m_source = source;
	}

	public void add(PSSMemberPathElemExpression id) {
		m_id_list.add(id);
	}

	public PSSDomainMap deduceDomain(PSSInst var) {
		return null;
	}

	public boolean validate(PSSInst var) {
		if (m_collection != null)
			return elementsUnique(var);
		// Every operand is resolved, also the only one of a list and those after an equal
		// pair, so a name that is not declared is reported whatever the values are.
		List<PSSVal> vals = new ArrayList<PSSVal>(m_id_list.size());
		for (PSSMemberPathElemExpression id : m_id_list)
			vals.add(id.getInst(var).toVal());
		for (int i = 0; i < vals.size() - 1; i++) {
			for (int j = i + 1; j < vals.size(); j++) {
				if (vals.get(i).Equal(vals.get(j)).toBool())
					return false;
			}
		}
		return true;
	}

	/**
	 * The form without braces, with the values the fields have now, the indexes of the
	 * slice included.
	 */
	private boolean elementsUnique(PSSInst var) {
		List<PSSInst> elems = elements(var);
		if (elems == null) {
			PSSMessage.Error("PSS 3.1 Section 13.1.10", m_operand_where
					+ "the operand of unique without braces shall be an array or a list: '" + m_source + "'");
			return false;
		}
		List<PSSInst> kept = slice(elems, m_from == null ? null : index(m_from, var),
				m_to == null ? null : index(m_to, var));
		List<PSSVal> vals = new ArrayList<PSSVal>(kept.size());
		for (PSSInst e : kept)
			vals.add(e.toVal());
		for (int i = 0; i < vals.size() - 1; i++) {
			for (int j = i + 1; j < vals.size(); j++) {
				if (vals.get(i).Equal(vals.get(j)).toBool())
					return false;
			}
		}
		return true;
	}

	/** The elements of the array or list of the form without braces; null for another operand. */
	private List<PSSInst> elements(PSSInst var) {
		PSSInst coll = m_collection.getInst(var);
		if (coll instanceof PSSArrayInst)
			return ((PSSArrayInst) coll).elements();
		if (coll instanceof PSSListInst)
			return ((PSSListInst) coll).elements();
		return null;
	}

	/**
	 * The elements that a slice keeps: those from the left index, when that is not
	 * negative, to the right index, when that is below the size. The slice is empty, and
	 * the constraint holds, when the left index is greater than the right one or not below
	 * the size, or the right index is negative.
	 *
	 * @param from the left index, or null when it is not written
	 * @param to   the right index, or null when it is not written
	 */
	private static List<PSSInst> slice(List<PSSInst> elems, BigInteger from, BigInteger to) {
		BigInteger size = BigInteger.valueOf(elems.size());
		if (from == null)
			from = BigInteger.ZERO;
		if (to == null)
			to = size.subtract(BigInteger.ONE);
		if (from.compareTo(to) > 0 || from.compareTo(size) >= 0 || to.signum() < 0)
			return Collections.emptyList();
		return elems.subList(from.max(BigInteger.ZERO).intValue(), to.min(size.subtract(BigInteger.ONE)).intValue() + 1);
	}

	/**
	 * The instances whose values the constraint compares in scope, when they are the same
	 * whatever the solver draws: the attributes in the braces, or the elements that the
	 * slice keeps. Null when they are not: an operand that is a call or whose index reads a
	 * variable, a slice index that reads a variable, or an operand of the form without
	 * braces that is no array or list, which validate reports.
	 *
	 * @param scope      the instance the constraint is evaluated in
	 * @param isVariable the fields the solver draws
	 */
	List<PSSInst> operands(PSSInst scope, Predicate<PSSInst> isVariable) {
		if (m_collection == null) {
			List<PSSInst> res = new ArrayList<PSSInst>(m_id_list.size());
			for (PSSMemberPathElemExpression id : m_id_list) {
				if (!id.namesOneInstance(scope, isVariable))
					return null;
				PSSInst inst = id.getInst(scope);
				if (inst instanceof PSSIntInst && ((PSSIntInst) inst).isAccessBitSelect()) {
					inst.toVal();	// clears the bit-select that resolving the operand set
					return null;
				}
				res.add(inst);
			}
			return res;
		}
		BigInteger[] bounds = new BigInteger[2];
		PSSExpression[] written = { m_from, m_to };
		for (int i = 0; i < 2; i++) {
			if (written[i] == null)
				continue;
			PSSLinear index = PSSLinear.of(written[i], scope, isVariable);
			if (index == null || !index.terms().isEmpty())
				return null;
			bounds[i] = index.constant();
		}
		if (!m_collection.namesOneInstance(scope, isVariable))
			return null;
		List<PSSInst> elems = elements(scope);
		return elems == null ? null : slice(elems, bounds[0], bounds[1]);
	}

	/** The value of the slice index e; PSS 3.1 Section 8.5.9 makes it an integer expression. */
	private BigInteger index(PSSExpression e, PSSInst var) {
		PSSVal v = e.eval(var);
		if (!(v instanceof PSSIntVal))
			PSSMessage.Error("PSS 3.1 Section 8.5.9", m_operand_where
					+ "an index of an array slice shall be an integer expression: '" + m_source + "'");
		return v.toBigInteger();
	}

	public String getText() {
		if (m_collection != null)
			return "unique " + collectionText();
		StringBuilder sb = new StringBuilder("unique { ");
		for (int i = 0; i < m_id_list.size(); i++) {
			if (i > 0) {
				sb.append(", ");
			}
			sb.append(m_id_list.get(i).toString());
		}
		sb.append(" }");
		return sb.toString();
	}

	/** The operand of the form without braces, with its slice. */
	private String collectionText() {
		if (m_from == null && m_to == null)
			return m_collection.toString();
		return m_collection.toString() + "[" + (m_from == null ? "" : PSSExpression.writtenText(m_from)) + ".."
				+ (m_to == null ? "" : PSSExpression.writtenText(m_to)) + "]";
	}

	public void dump(String indent) {
		if (m_collection != null) {
			System.out.println(indent + "unique " + collectionText());
			return;
		}
		System.out.print(indent + "unique {");
		for (PSSMemberPathElemExpression item : m_id_list) {
			System.out.print(item.toString() + ',');
		}
		System.out.println("}");
	}
}

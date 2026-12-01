package pssgen.solver;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;

import pssgen.expr.PSSAggregateExpression;
import pssgen.expr.PSSExpression;
import pssgen.expr.PSSLinear;
import pssgen.expr.PSSOpenRangeListExpression;
import pssgen.expr.PSSRefPathExpression;
import pssgen.expr.PSSRelation;
import pssgen.inst.PSSArrayInst;
import pssgen.inst.PSSEnumInst;
import pssgen.inst.PSSIAggregate;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSIntInst;
import pssgen.inst.PSSListInst;
import pssgen.util.PSSException;
import pssgen.value.PSSIntVal;
import pssgen.value.PSSRangeVal;
import pssgen.value.PSSVal;

/**
 * Bounds propagation over the comparisons of a solver's hard constraints: every
 * top-level expression constraint, split at '&&', whose two sides are linear
 * (PSSLinear) or which is 'x in [constant list]', 'x in [list]' with values and range
 * bounds in linear form that read a variable (see ranges), or 'x in coll' over an array
 * or a list (see Member), and every '||' of such comparisons, each operand split at
 * '&&' too; and over every top-level 'unique' whose operands are int or bit fields (see
 * Distinct).
 * Other constraints are only checked after sampling.
 */
public final class PSSPropagator {

	/** at most this many sweeps over the comparisons */
	static final int MAX_SWEEPS = 64;

	/**
	 * The operands of a 'unique' (PSS 3.1 Section 13.1.10): no two of them have one value.
	 */
	private static final class Distinct {
		/** the operands that are variables, each once */
		final List<PSSInst> vars = new ArrayList<PSSInst>();
		/** the values of the operands that are no variables */
		final TreeSet<BigInteger> values = new TreeSet<BigInteger>();
		/** two operands are one variable, or two that are no variables have one value */
		boolean never;
	}

	/**
	 * 'left in coll' over the elements of an array or a list (PSS 3.1 Section 8.5.9): the
	 * value of left is the value of one of the elements. Left is a variable or a value.
	 */
	private static final class Member {
		/** the variable of left; null when left is the value leftValue */
		final PSSInst left;
		final BigInteger leftValue;
		/** the elements that are variables, each once */
		final List<PSSInst> vars = new ArrayList<PSSInst>();
		/** the values of the elements that are no variables */
		final TreeSet<BigInteger> values = new TreeSet<BigInteger>();

		Member(PSSInst left, BigInteger leftValue) {
			this.left = left;
			this.leftValue = leftValue;
		}
	}

	/**
	 * 'diff op 0' with diff = left - right, or 'var in list', or a '||': the comparisons
	 * of each of its operands, of which those of one operand hold; or a 'unique'; or a
	 * 'left in coll' over the elements of a collection.
	 */
	private static final class Item {
		final PSSRelation.Op op;
		final PSSLinear diff;
		final PSSInst var;
		final List<PSSVal> list;
		final List<List<Item>> any;
		final Distinct distinct;
		final Member member;

		Item(PSSRelation.Op op, PSSLinear diff) {
			this.op = op;
			this.diff = diff;
			this.var = null;
			this.list = null;
			this.any = null;
			this.distinct = null;
			this.member = null;
		}

		Item(PSSInst var, List<PSSVal> list) {
			this.op = PSSRelation.Op.IN;
			this.diff = null;
			this.var = var;
			this.list = list;
			this.any = null;
			this.distinct = null;
			this.member = null;
		}

		Item(List<List<Item>> any) {
			this.op = null;
			this.diff = null;
			this.var = null;
			this.list = null;
			this.any = any;
			this.distinct = null;
			this.member = null;
		}

		Item(Distinct distinct) {
			this.op = null;
			this.diff = null;
			this.var = null;
			this.list = null;
			this.any = null;
			this.distinct = distinct;
			this.member = null;
		}

		Item(Member member) {
			this.op = null;
			this.diff = null;
			this.var = null;
			this.list = null;
			this.any = null;
			this.distinct = null;
			this.member = member;
		}

		/** Adds the variables of this item to vars, in the order they first appear. */
		void variables(List<PSSInst> vars) {
			if (member != null) {
				if (member.left != null && !vars.contains(member.left))
					vars.add(member.left);
				for (PSSInst v : member.vars) {
					if (!vars.contains(v))
						vars.add(v);
				}
			} else if (distinct != null) {
				for (PSSInst v : distinct.vars) {
					if (!vars.contains(v))
						vars.add(v);
				}
			} else if (any != null) {
				for (List<Item> operand : any) {
					for (Item item : operand)
						item.variables(vars);
				}
			} else if (var != null) {
				if (!vars.contains(var))
					vars.add(var);
			} else {
				for (PSSInst v : diff.terms().keySet()) {
					if (!vars.contains(v))
						vars.add(v);
				}
			}
		}
	}

	private final List<Item> m_items = new ArrayList<Item>();
	private final List<PSSInst> m_vars = new ArrayList<PSSInst>();
	/** the variables of the comparisons, and those of the 'unique' items */
	private final Set<PSSInst> m_compared = new HashSet<PSSInst>();
	private final Set<PSSInst> m_distinct = new HashSet<PSSInst>();
	private PSSInst m_empty;

	/**
	 * Reads the comparisons of constraints. Fields that are not variables count
	 * with their value at this time.
	 *
	 * @param constraints the hard constraints of a solver, by the instance they are
	 *                    evaluated in
	 * @param isVariable  the int, bit and bool fields the solver draws
	 */
	public PSSPropagator(Map<PSSInst, PSSConstraintList> constraints, Predicate<PSSInst> isVariable) {
		for (Map.Entry<PSSInst, PSSConstraintList> e : constraints.entrySet()) {
			PSSInst scope = e.getKey();
			PSSConstraintList list = e.getValue();
			for (int i = 0; i < list.size(); i++) {
				PSSConstraint c = list.get(i);
				if (c instanceof PSSUniqueConstraint) {
					Item item = distinct((PSSUniqueConstraint) c, scope, isVariable);
					if (item != null) {
						item.variables(m_vars);
						m_distinct.addAll(item.distinct.vars);
						m_items.add(item);
					}
				} else if (c instanceof PSSExpressionConstraint) {
					try {
						if (addAggregate((PSSExpressionConstraint) c, scope, isVariable))
							continue;
					} catch (RuntimeException ex) {
						if (!PSSException.isFailedDraw(ex))
							throw ex;
						continue;
					}
					List<Item> items = new ArrayList<Item>();
					addRequired(((PSSExpressionConstraint) c).getExpression(), scope, isVariable, false, false, items);
					for (Item item : items) {
						List<PSSInst> of = new ArrayList<PSSInst>();
						item.variables(of);
						m_compared.addAll(of);
						item.variables(m_vars);
						m_items.add(item);
					}
				}
			}
		}
	}

	/**
	 * '==' of an aggregate, which PSS 3.1 Section 8.5.3 compares element by element: each
	 * variable that the aggregate comprises is in the values the comparison leaves it, as
	 * the left operand of 'in' is in its list. That holds for every draw only when the right
	 * side reads no variable (see isFixed); another right side leaves the comparison to
	 * the check of the draw.
	 *
	 * @return whether c is such a comparison
	 */
	private boolean addAggregate(PSSExpressionConstraint c, PSSInst scope, Predicate<PSSInst> isVariable) {
		PSSRelation r = c.getExpression().relation();
		if (r == null || r.op != PSSRelation.Op.EQ || r.left == null || r.right == null)
			return false;
		if (!(r.left.getInst(scope) instanceof PSSIAggregate))
			return false;
		if (!isFixed(r.right, scope, isVariable))
			return true;
		for (Map.Entry<PSSInst, PSSDomain> e : c.deduceDomain(scope).getMap().entrySet()) {
			if (isVariable.test(e.getKey()) && e.getValue() instanceof PSSIntDomain) {
				addVar(e.getKey());
				m_items.add(new Item(e.getKey(), ((PSSIntDomain) e.getValue()).getValList()));
			}
		}
		return true;
	}

	/**
	 * Whether e is an aggregate value that no draw changes: an aggregate instance that
	 * comprises no variable, named by a path without an index or a call, which a draw
	 * could give another value, or an aggregate literal of such values and of integer and
	 * Boolean expressions without a variable.
	 */
	private static boolean isFixed(PSSExpression e, PSSInst scope, Predicate<PSSInst> isVariable) {
		if (e instanceof PSSAggregateExpression) {
			for (PSSExpression item : ((PSSAggregateExpression) e).getList()) {
				if (!isFixed(item, scope, isVariable))
					return false;
			}
			return true;
		}
		PSSInst inst = e.getInst(scope);
		if (inst instanceof PSSIAggregate) {
			if (!(e instanceof PSSRefPathExpression) || ((PSSRefPathExpression) e).plainIds() == null)
				return false;
			for (PSSInst part : PSSDefault.scalarsOf(inst)) {
				if (isVariable.test(part))
					return false;
			}
			return true;
		}
		PSSLinear form = PSSLinear.of(e, scope, isVariable);
		return form != null && form.terms().isEmpty();
	}

	/**
	 * Adds to items the comparisons that e requires: those of both sides of each '&&',
	 * and for a '||' one item of the comparisons of its operands. A '||' with an operand
	 * that gives no comparison narrows nothing and is left to the check of the draw, as
	 * is every expression that is not one of these comparisons.
	 *
	 * PSS 3.1 Section 8.4.4 evaluates an operand of '&&' or '||' that is not the first
	 * only when the operands before it do not decide the result. The current values do
	 * not tell whether they do in the draw to come, so guarded marks such an operand: a
	 * comparison in it that these values give an error for is left to the check of the
	 * draw, which evaluates it, and reports the error, when the draw gets that far.
	 *
	 * An operand of a '||' gives its comparisons as they are written only: a reference of
	 * type bool or a negation in it gives none, so such a '||' is left to the check of
	 * the draw.
	 *
	 * @param guarded     whether e is, or is part of, an operand of '&&' or '||' that is
	 *                    not the first one
	 * @param alternative whether e is, or is part of, an operand of a '||'
	 */
	private void addRequired(PSSExpression e, PSSInst scope, Predicate<PSSInst> isVariable, boolean guarded,
			boolean alternative, List<Item> items) {
		boolean first = true;
		for (PSSExpression part : PSSRelation.required(e)) {
			boolean part_guarded = guarded || !first;
			first = false;
			List<PSSExpression> operands = PSSRelation.alternatives(part);
			if (operands != null) {
				List<List<Item>> any = new ArrayList<List<Item>>();
				for (PSSExpression operand : operands) {
					List<Item> of = new ArrayList<Item>();
					addRequired(operand, scope, isVariable, part_guarded || operand != operands.get(0), true, of);
					if (of.isEmpty()) {
						any = null;
						break;
					}
					any.add(of);
				}
				if (any != null)
					items.add(new Item(any));
				continue;
			}
			try {
				PSSRelation r = alternative ? PSSRelation.of(part) : PSSRelation.of(part, scope);
				Item item = r == null ? null : item(r, scope, isVariable);
				if (item != null)
					items.add(item);
			} catch (RuntimeException ex) {
				// A path that the current values cannot resolve (PSSException.failedDraw)
				// leaves the comparison to the check of the draw.
				if (!part_guarded && !PSSException.isFailedDraw(ex))
					throw ex;
			}
		}
	}

	/**
	 * The item of the comparison r, or null when r is not one that is propagated. A side
	 * that reads a drawn signed field by its bits (PSSLinear.byBits) is v for v from 0 on
	 * and v + 2^N for a negative v, so the item is a '||' of the two: 'v &gt;= 0' with the
	 * comparison of v, and 'v &lt; 0' with the comparison of v + 2^N.
	 */
	private static Item item(PSSRelation r, PSSInst scope, Predicate<PSSInst> isVariable) {
		PSSLinear[] left = PSSLinear.byBits(r.left, scope, isVariable);
		PSSLinear[] right = r.op == PSSRelation.Op.IN ? null : PSSLinear.byBits(r.right, scope, isVariable);
		if (left == null && right == null)
			return item(r, PSSLinear.of(r.left, scope, isVariable), null, scope, isVariable);
		if (left != null && right != null)
			return null;
		PSSLinear[] field = left != null ? left : right;
		List<List<Item>> any = new ArrayList<List<Item>>();
		for (int negative = 0; negative < 2; negative++) {
			Item sign = new Item(negative == 0 ? PSSRelation.Op.GE : PSSRelation.Op.LT, field[0]);
			Item item;
			if (left == null)
				item = item(r, PSSLinear.of(r.left, scope, isVariable), right[negative], scope, isVariable);
			else if (r.op == PSSRelation.Op.IN && r.right instanceof PSSOpenRangeListExpression)
				item = inList(r, left[negative], scope, isVariable);
			else
				item = item(r, left[negative], null, scope, isVariable);
			if (item == null)
				return null;
			any.add(List.of(sign, item));
		}
		return new Item(any);
	}

	/**
	 * The item of the comparison r with left the form of its left side, and right the form
	 * of its right side, or null to take the form of r.right; null when r is not one that
	 * is propagated.
	 */
	private static Item item(PSSRelation r, PSSLinear left, PSSLinear right, PSSInst scope,
			Predicate<PSSInst> isVariable) {
		if (r.op == PSSRelation.Op.IN && !(r.right instanceof PSSOpenRangeListExpression))
			return member(left, r.right.fieldInst(scope), isVariable);
		if (r.op == PSSRelation.Op.IN) {
			if (left == null || left.constant().signum() != 0)
				return null;
			return inList(r, left, scope, isVariable);
		}
		if (right == null)
			right = PSSLinear.of(PSSExpression.expecting(r.right, r.left, scope), scope, isVariable);
		if (left == null || right == null)
			return null;
		PSSLinear diff = PSSLinear.difference(left, right);
		if (diff.terms().isEmpty())
			return null;
		return new Item(r.op, diff);
	}

	/**
	 * The item of 'left in [list]', with left the form of the left side, a variable plus a
	 * constant: the variable in the values of the list less the constant; null when left
	 * is no such form.
	 */
	private static Item inList(PSSRelation r, PSSLinear left, PSSInst scope, Predicate<PSSInst> isVariable) {
		if (left.terms().size() != 1)
			return null;
		Map.Entry<PSSInst, BigInteger> t = left.terms().entrySet().iterator().next();
		if (!t.getValue().equals(BigInteger.ONE))
			return null;
		List<PSSVal> list = PSSLinear.constantList(r.right, scope, isVariable);
		if (list == null)
			return ranges(left, r, scope, isVariable);
		return new Item(t.getKey(), left.constant().signum() == 0 ? list : moved(list, left.constant().negate()));
	}

	/** The values of list, integers and ranges of integers, each moved by by. */
	private static List<PSSVal> moved(List<PSSVal> list, BigInteger by) {
		List<PSSVal> res = new ArrayList<PSSVal>();
		for (PSSVal v : list) {
			res.add(v.isRangeVal()
				? new PSSRangeVal(v.getMin().toBigInteger().add(by), v.getMax().toBigInteger().add(by))
				: new PSSIntVal(v.toBigInteger().add(by)));
		}
		return res;
	}

	/**
	 * The item of 'left in [list]' with a list that reads a variable (see
	 * PSSLinear.constantList), as a '||' of one operand per item of the list (PSS 3.1
	 * Section 8.5.9): 'left == value' for a value, 'left >= low' and 'left <= high' for a
	 * range, as those comparisons give their items with the forms of PSSLinear.of. Null,
	 * leaving the comparison to the check of the draw, when a bound has no linear form or
	 * a comparison is one that reads no variable.
	 */
	private static Item ranges(PSSLinear left, PSSRelation r, PSSInst scope, Predicate<PSSInst> isVariable) {
		List<PSSLinear[]> bounds = PSSLinear.rangeBounds((PSSOpenRangeListExpression) r.right, scope, isVariable,
				r.left);
		if (bounds == null)
			return null;
		List<List<Item>> any = new ArrayList<List<Item>>();
		for (PSSLinear[] b : bounds) {
			List<Item> operand = new ArrayList<Item>();
			PSSRelation.Op[] ops = b.length == 1 ? new PSSRelation.Op[] { PSSRelation.Op.EQ }
					: new PSSRelation.Op[] { PSSRelation.Op.GE, PSSRelation.Op.LE };
			for (int i = 0; i < b.length; i++) {
				PSSLinear diff = PSSLinear.difference(left, b[i]);
				if (diff.terms().isEmpty())
					return null;
				operand.add(new Item(ops[i], diff));
			}
			any.add(operand);
		}
		return any.isEmpty() ? null : new Item(any);
	}

	/**
	 * The item of 'left in coll' with coll an array or a list (PSS 3.1 Section 8.5.9: the
	 * value of left is one of the elements; see Member). Values are compared as numbers,
	 * as the check of the draw (PSSInExpression.eval) compares them. The draw of the
	 * elements one after the other then narrows the last one that can take the value of
	 * left to it when none before it has that value. Null, leaving the comparison to the
	 * check of the draw, when:
	 * <ul>
	 * <li>left is neither a value nor a variable of its own (as 'x', not 'x + 1'), or it
	 * is a variable that is no int or bit field (an enum field is drawn from its items);
	 * a left value, of whatever field, counts as its number;</li>
	 * <li>coll is no field (a call, say) or another collection than an array or a list,
	 * or an element is no int or bit field, is an enum field, or is read by a bit-select
	 * (PSSLinear.ofInst);</li>
	 * <li>an element is left itself, or a value equal to left, so that the comparison
	 * holds in every draw;</li>
	 * <li>no element is a variable and left is none either; with an empty coll, or with
	 * no element equal to a left value, this is a comparison that holds in no draw, which
	 * the check of the draw reports.</li>
	 * </ul>
	 */
	private static Item member(PSSLinear left, PSSInst coll, Predicate<PSSInst> isVariable) {
		List<PSSInst> elements = coll instanceof PSSArrayInst ? ((PSSArrayInst) coll).elements()
				: coll instanceof PSSListInst ? ((PSSListInst) coll).elements() : null;
		if (left == null || elements == null)
			return null;
		Member m;
		if (left.terms().isEmpty()) {
			m = new Member(null, left.constant());
		} else {
			Map.Entry<PSSInst, BigInteger> t = left.terms().entrySet().iterator().next();
			if (left.terms().size() != 1 || !t.getValue().equals(BigInteger.ONE) || left.constant().signum() != 0
					|| !(t.getKey() instanceof PSSIntInst) || t.getKey() instanceof PSSEnumInst)
				return null;
			m = new Member(t.getKey(), null);
		}
		for (PSSInst element : elements) {
			if (!(element instanceof PSSIntInst) || element instanceof PSSEnumInst)
				return null;
			PSSLinear form = PSSLinear.ofInst(element, isVariable);
			if (form == null)
				return null;
			if (form.terms().isEmpty()) {
				if (m.left == null && form.constant().equals(m.leftValue))
					return null;
				m.values.add(form.constant());
			} else {
				PSSInst v = form.terms().keySet().iterator().next();
				if (v == m.left)
					return null;
				if (!m.vars.contains(v))
					m.vars.add(v);
			}
		}
		if (m.left == null && m.vars.isEmpty())
			return null;
		return new Item(m);
	}

	private void addVar(PSSInst v) {
		m_compared.add(v);
		if (!m_vars.contains(v))
			m_vars.add(v);
	}

	/**
	 * The item of the 'unique' c, or null when it is left to the check of the draw: its
	 * operands are not the same in every draw (PSSUniqueConstraint.operands), one of them
	 * is no int or bit field (an enum field is drawn from its items, not from the values of
	 * its domain), or none of them is a variable.
	 */
	private static Item distinct(PSSUniqueConstraint c, PSSInst scope, Predicate<PSSInst> isVariable) {
		List<PSSInst> operands;
		try {
			operands = c.operands(scope, isVariable);
		} catch (RuntimeException ex) {
			if (!PSSException.isFailedDraw(ex))
				throw ex;
			return null;
		}
		if (operands == null)
			return null;
		Distinct d = new Distinct();
		for (PSSInst inst : operands) {
			if (!(inst instanceof PSSIntInst) || inst instanceof PSSEnumInst)
				return null;
			if (isVariable.test(inst)) {
				if (d.vars.contains(inst))
					d.never = true;
				else
					d.vars.add(inst);
			} else if (!d.values.add(inst.toVal().toBigInteger())) {
				d.never = true;
			}
		}
		return d.vars.isEmpty() ? null : new Item(d);
	}

	/** The variables of the comparisons, in the order they first appear. */
	public List<PSSInst> variables() {
		return m_vars;
	}

	/**
	 * The forms 'diff' of the equalities 'diff == 0' that every solution satisfies, in the
	 * order of the constraints: those of the top-level comparisons, split at '&&'. Those
	 * of a '||', of 'in' and of a side read by its bits are left out, as one operand of
	 * them holds and not each.
	 */
	List<PSSLinear> equalities() {
		List<PSSLinear> res = new ArrayList<PSSLinear>();
		for (Item item : m_items) {
			if (item.op == PSSRelation.Op.EQ && item.diff != null)
				res.add(item.diff);
		}
		return res;
	}

	/**
	 * True when v is an operand of a 'unique' item. The solver draws such a variable by
	 * value (PSSIntDomain.evenly): the values that the other operands have taken cut its
	 * domain into pieces that say nothing about how often a value is to be drawn.
	 */
	public boolean inUnique(PSSInst v) {
		return m_distinct.contains(v);
	}

	/**
	 * True when v is a variable through 'unique' items alone. No comparison narrows it
	 * here, so the solver starts it from the domain that its other constraints leave it.
	 */
	public boolean onlyInUnique(PSSInst v) {
		return m_distinct.contains(v) && !m_compared.contains(v);
	}

	/** The variable whose domain the last failed narrow() emptied. */
	public PSSInst emptyVariable() {
		return m_empty;
	}

	/**
	 * Narrows dom, which holds a domain for every variable, to a fixed point (at most
	 * MAX_SWEEPS sweeps). Returns false, with emptyVariable() set, when a domain
	 * becomes empty.
	 */
	public boolean narrow(Map<PSSInst, PSSIntDomain> dom) {
		m_empty = null;
		return narrow(m_items, dom);
	}

	/** narrow(dom) by items. */
	private boolean narrow(List<Item> items, Map<PSSInst, PSSIntDomain> dom) {
		for (int sweep = 0; sweep < MAX_SWEEPS; sweep++) {
			boolean changed = false;
			for (Item item : items) {
				if (item.member != null) {
					changed |= narrowMember(dom, item.member);
				} else if (item.distinct != null) {
					changed |= narrowDistinct(dom, item.distinct);
				} else if (item.any != null) {
					changed |= narrowAny(dom, item);
				} else if (item.op == PSSRelation.Op.IN) {
					changed |= update(dom, item.var, dom.get(item.var).reduceDomainIn(item.list));
				} else {
					for (Map.Entry<PSSInst, BigInteger> t : item.diff.terms().entrySet()) {
						changed |= update(dom, t.getKey(), narrowTerm(dom, item, t.getKey(), t.getValue()));
					}
				}
				if (m_empty != null)
					return false;
			}
			if (!changed)
				break;
		}
		return true;
	}

	/**
	 * Narrows dom by a '||': each variable keeps the values that the comparisons of one
	 * operand leave it, the operands that empty a domain left out. When every operand
	 * empties one, the first variable of the item is the empty one.
	 */
	private boolean narrowAny(Map<PSSInst, PSSIntDomain> dom, Item item) {
		List<PSSInst> vars = new ArrayList<PSSInst>();
		item.variables(vars);
		Map<PSSInst, List<PSSIntDomain>> left = new LinkedHashMap<PSSInst, List<PSSIntDomain>>();
		for (PSSInst v : vars)
			left.put(v, new ArrayList<PSSIntDomain>());
		boolean open = false;
		for (List<Item> operand : item.any) {
			LinkedHashMap<PSSInst, PSSIntDomain> d = copy(dom);
			boolean holds = narrow(operand, d);
			m_empty = null;
			if (!holds)
				continue;
			open = true;
			for (PSSInst v : vars)
				left.get(v).add(d.get(v));
		}
		if (!open) {
			m_empty = vars.get(0);
			return true;
		}
		boolean changed = false;
		for (PSSInst v : vars) {
			PSSIntDomain d = union(left.get(v));
			if (!sameValues(d, dom.get(v)))
				changed |= update(dom, v, d);
		}
		return changed;
	}

	/**
	 * Narrows dom by a Member: the elements that can have a value of left are its
	 * candidates. Left keeps the values that a candidate can have; a candidate that is the
	 * only one, no element value being a value of left, keeps the values of left. With no
	 * candidate the variable of left, or else the first element variable, is the empty
	 * one. One sweep reads each element domain once or twice.
	 */
	private boolean narrowMember(Map<PSSInst, PSSIntDomain> dom, Member m) {
		PSSIntDomain left = m.left != null ? dom.get(m.left) : single(m.leftValue);
		List<PSSVal> fits = new ArrayList<PSSVal>();
		for (BigInteger value : m.values) {
			if (left.InRange(new PSSIntVal(value)).toBool())
				fits.add(new PSSIntVal(value));
		}
		boolean valueFits = !fits.isEmpty();
		PSSInst only = null;
		int candidates = 0;
		for (PSSInst v : m.vars) {
			PSSIntDomain d = dom.get(v).join(left.getValList());
			if (d.isEmpty())
				continue;
			candidates++;
			only = v;
			if (m.left != null)
				fits.addAll(d.getValList());
		}
		if (candidates == 0 && !valueFits) {
			m_empty = m.left != null ? m.left : m.vars.get(0);
			return true;
		}
		boolean changed = false;
		if (m.left != null) {
			PSSIntDomain d = new PSSIntDomain();
			for (BigInteger[] r : PSSIntDomain.ranges(fits))
				d.addVal(r[0].equals(r[1]) ? new PSSIntVal(r[0]) : new PSSRangeVal(r[0], r[1]));
			if (!sameValues(d, left))
				changed |= update(dom, m.left, d);
			left = dom.get(m.left);
		}
		if (candidates == 1 && !valueFits) {
			PSSIntDomain d = dom.get(only).join(left.getValList());
			if (!sameValues(d, dom.get(only)))
				changed |= update(dom, only, d);
		}
		return changed;
	}

	/**
	 * Narrows dom by a 'unique': a value that one operand has, as its only value or as an
	 * operand that is no variable, is a value of no other operand. Two operands with one
	 * such value leave no solution; the second of them is the empty variable.
	 */
	private boolean narrowDistinct(Map<PSSInst, PSSIntDomain> dom, Distinct item) {
		if (item.never) {
			m_empty = item.vars.get(0);
			return true;
		}
		TreeSet<BigInteger> taken = new TreeSet<BigInteger>(item.values);
		List<PSSInst> open = new ArrayList<PSSInst>();
		for (PSSInst v : item.vars) {
			BigInteger[] b = bounds(dom.get(v));
			if (!b[0].equals(b[1])) {
				open.add(v);
			} else if (!taken.add(b[0])) {
				m_empty = v;
				return true;
			}
		}
		boolean changed = false;
		// A variable left with one value takes it from the others in turn.
		for (boolean again = !taken.isEmpty(); again;) {
			again = false;
			for (Iterator<PSSInst> it = open.iterator(); it.hasNext();) {
				PSSInst v = it.next();
				PSSIntDomain d = without(dom.get(v), taken);
				if (d == null)
					continue;
				if (d.isEmpty()) {
					m_empty = v;
					return true;
				}
				dom.put(v, d);
				changed = true;
				BigInteger[] b = bounds(d);
				if (b[0].equals(b[1])) {
					taken.add(b[0]);
					it.remove();
					again = true;
				}
			}
		}
		return changed;
	}

	/** d without the values of taken, or null when d holds none of them. */
	private static PSSIntDomain without(PSSIntDomain d, TreeSet<BigInteger> taken) {
		List<PSSVal> list = d.getValList();
		PSSIntDomain res = null;
		for (int i = 0; i < list.size(); i++) {
			PSSVal item = list.get(i);
			BigInteger lo = item.isRangeVal() ? item.getMin().toBigInteger() : item.toBigInteger();
			BigInteger hi = item.isRangeVal() ? item.getMax().toBigInteger() : item.toBigInteger();
			Set<BigInteger> in = taken.subSet(lo, true, hi, true);
			if (in.isEmpty()) {
				if (res != null)
					res.addVal(item);
				continue;
			}
			if (res == null) {
				res = new PSSIntDomain();
				for (int j = 0; j < i; j++)
					res.addVal(list.get(j));
			}
			BigInteger from = lo;
			for (BigInteger t : in) {
				if (from.compareTo(t) < 0)
					res.addVal(piece(from, t.subtract(BigInteger.ONE)));
				from = t.add(BigInteger.ONE);
			}
			if (from.compareTo(hi) <= 0)
				res.addVal(piece(from, hi));
		}
		return res;
	}

	/** The values from min to max as an element of a domain. */
	private static PSSVal piece(BigInteger min, BigInteger max) {
		return min.equals(max) ? new PSSIntVal(min) : new PSSRangeVal(min, max);
	}

	/** The values of the domains of list, which is not empty, as ranges in ascending order. */
	private static PSSIntDomain union(List<PSSIntDomain> list) {
		if (list.size() == 1)
			return list.get(0);
		PSSIntDomain res = new PSSIntDomain();
		List<PSSVal> all = new ArrayList<PSSVal>();
		for (PSSIntDomain d : list)
			all.addAll(d.getValList());
		for (BigInteger[] r : PSSIntDomain.ranges(all))
			res.addVal(r[0].equals(r[1]) ? new PSSIntVal(r[0]) : new PSSRangeVal(r[0], r[1]));
		return res;
	}

	/** True when a and b hold the same values. */
	private static boolean sameValues(PSSIntDomain a, PSSIntDomain b) {
		List<BigInteger[]> x = PSSIntDomain.ranges(a.getValList()), y = PSSIntDomain.ranges(b.getValList());
		if (x.size() != y.size())
			return false;
		for (int i = 0; i < x.size(); i++) {
			if (!x.get(i)[0].equals(y.get(i)[0]) || !x.get(i)[1].equals(y.get(i)[1]))
				return false;
		}
		return true;
	}

	private boolean update(Map<PSSInst, PSSIntDomain> dom, PSSInst v, PSSIntDomain d) {
		if (d.isEmpty()) {
			m_empty = v;
			return true;
		}
		// The same values in other elements are no change: a join with an 'in' list whose
		// items overlap repeats the values they share, more of them on each sweep.
		PSSIntDomain old = dom.get(v);
		if (sameValues(d, old) && d.sameSelects(old))
			return false;
		dom.put(v, d);
		return true;
	}

	/** the domain of v that 'a * v + rest op 0' leaves, rest bounded by the other domains */
	private static PSSIntDomain narrowTerm(Map<PSSInst, PSSIntDomain> dom, Item item, PSSInst v, BigInteger a) {
		BigInteger lo = item.diff.constant();
		BigInteger hi = item.diff.constant();
		for (Map.Entry<PSSInst, BigInteger> t : item.diff.terms().entrySet()) {
			if (t.getKey() == v)
				continue;
			BigInteger[] b = bounds(dom.get(t.getKey()));
			BigInteger c = t.getValue();
			BigInteger p = c.multiply(b[0]), q = c.multiply(b[1]);
			lo = lo.add(p.min(q));
			hi = hi.add(p.max(q));
		}
		// a * v op -rest, for rest in [lo, hi]
		PSSIntDomain d = dom.get(v);
		switch (item.op) {
		case EQ:
			return atMost(atLeast(d, a, hi.negate()), a, lo.negate());
		case LE:
			return atMost(d, a, lo.negate());
		case LT:
			return atMost(d, a, lo.negate().subtract(BigInteger.ONE));
		case GE:
			return atLeast(d, a, hi.negate());
		case GT:
			return atLeast(d, a, hi.negate().add(BigInteger.ONE));
		case NE:
			if (lo.equals(hi)) {
				BigInteger[] qr = lo.negate().divideAndRemainder(a);
				if (qr[1].signum() == 0)
					return d.reduceDomainNotEqual(new PSSIntVal(qr[0]));
			}
			return d;
		default:
			return d;
		}
	}

	/** d restricted to a * v <= k */
	private static PSSIntDomain atMost(PSSIntDomain d, BigInteger a, BigInteger k) {
		if (a.signum() > 0)
			return d.reduceDomainLessEqual(new PSSIntVal(floorDiv(k, a)));
		return d.reduceDomainGreaterEqual(new PSSIntVal(ceilDiv(k, a)));
	}

	/** d restricted to a * v >= k */
	private static PSSIntDomain atLeast(PSSIntDomain d, BigInteger a, BigInteger k) {
		if (a.signum() > 0)
			return d.reduceDomainGreaterEqual(new PSSIntVal(ceilDiv(k, a)));
		return d.reduceDomainLessEqual(new PSSIntVal(floorDiv(k, a)));
	}

	static BigInteger floorDiv(BigInteger x, BigInteger y) {
		BigInteger[] qr = x.divideAndRemainder(y);
		if (qr[1].signum() != 0 && (qr[1].signum() != y.signum()))
			return qr[0].subtract(BigInteger.ONE);
		return qr[0];
	}

	static BigInteger ceilDiv(BigInteger x, BigInteger y) {
		BigInteger[] qr = x.divideAndRemainder(y);
		if (qr[1].signum() != 0 && (qr[1].signum() == y.signum()))
			return qr[0].add(BigInteger.ONE);
		return qr[0];
	}

	/** {min, max} of a non-empty domain */
	static BigInteger[] bounds(PSSIntDomain d) {
		BigInteger min = null, max = null;
		for (PSSVal item : d.getValList()) {
			BigInteger lo = item.isRangeVal() ? item.getMin().toBigInteger() : item.toBigInteger();
			BigInteger hi = item.isRangeVal() ? item.getMax().toBigInteger() : item.toBigInteger();
			min = min == null ? lo : min.min(lo);
			max = max == null ? hi : max.max(hi);
		}
		return new BigInteger[] { min, max };
	}

	/** the domain {value} */
	static PSSIntDomain single(BigInteger value) {
		return new PSSIntDomain(new PSSIntVal(value));
	}

	/** a copy of every domain of dom */
	static LinkedHashMap<PSSInst, PSSIntDomain> copy(Map<PSSInst, PSSIntDomain> dom) {
		return new LinkedHashMap<PSSInst, PSSIntDomain>(dom);
	}
}

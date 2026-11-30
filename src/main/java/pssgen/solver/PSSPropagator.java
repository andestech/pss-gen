package pssgen.solver;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import pssgen.expr.PSSAggregateExpression;
import pssgen.expr.PSSExpression;
import pssgen.expr.PSSLinear;
import pssgen.expr.PSSRefPathExpression;
import pssgen.expr.PSSRelation;
import pssgen.inst.PSSIAggregate;
import pssgen.inst.PSSInst;
import pssgen.util.PSSException;
import pssgen.value.PSSIntVal;
import pssgen.value.PSSRangeVal;
import pssgen.value.PSSVal;

/**
 * Bounds propagation over the comparisons of a solver's hard constraints: every
 * top-level expression constraint, split at '&&', whose two sides are linear
 * (PSSLinear) or which is 'x in [constant list]', and every '||' of such comparisons,
 * each operand split at '&&' too. Other constraints are only checked after sampling.
 */
public final class PSSPropagator {

	/** at most this many sweeps over the comparisons */
	static final int MAX_SWEEPS = 64;

	/**
	 * 'diff op 0' with diff = left - right, or 'var in list', or a '||': the comparisons
	 * of each of its operands, of which those of one operand hold.
	 */
	private static final class Item {
		final PSSRelation.Op op;
		final PSSLinear diff;
		final PSSInst var;
		final List<PSSVal> list;
		final List<List<Item>> any;

		Item(PSSRelation.Op op, PSSLinear diff) {
			this.op = op;
			this.diff = diff;
			this.var = null;
			this.list = null;
			this.any = null;
		}

		Item(PSSInst var, List<PSSVal> list) {
			this.op = PSSRelation.Op.IN;
			this.diff = null;
			this.var = var;
			this.list = list;
			this.any = null;
		}

		Item(List<List<Item>> any) {
			this.op = null;
			this.diff = null;
			this.var = null;
			this.list = null;
			this.any = any;
		}

		/** Adds the variables of this item to vars, in the order they first appear. */
		void variables(List<PSSInst> vars) {
			if (any != null) {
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
				if (c instanceof PSSExpressionConstraint) {
					try {
						if (addAggregate((PSSExpressionConstraint) c, scope, isVariable))
							continue;
					} catch (RuntimeException ex) {
						if (!PSSException.isFailedDraw(ex))
							throw ex;
						continue;
					}
					List<Item> items = new ArrayList<Item>();
					addRequired(((PSSExpressionConstraint) c).getExpression(), scope, isVariable, items);
					for (Item item : items) {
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
	 */
	private void addRequired(PSSExpression e, PSSInst scope, Predicate<PSSInst> isVariable, List<Item> items) {
		for (PSSExpression part : PSSRelation.required(e)) {
			List<PSSExpression> operands = PSSRelation.alternatives(part);
			if (operands != null) {
				List<List<Item>> any = new ArrayList<List<Item>>();
				for (PSSExpression operand : operands) {
					List<Item> of = new ArrayList<Item>();
					addRequired(operand, scope, isVariable, of);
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
			PSSRelation r = PSSRelation.of(part);
			if (r == null)
				continue;
			try {
				Item item = item(r, scope, isVariable);
				if (item != null)
					items.add(item);
			} catch (RuntimeException ex) {
				// A path that the current values cannot resolve (PSSException.failedDraw)
				// leaves the comparison to the check of the draw.
				if (!PSSException.isFailedDraw(ex))
					throw ex;
			}
		}
	}

	/** The item of the comparison r, or null when r is not one that is propagated. */
	private static Item item(PSSRelation r, PSSInst scope, Predicate<PSSInst> isVariable) {
		PSSLinear left = PSSLinear.of(r.left, scope, isVariable);
		if (r.op == PSSRelation.Op.IN) {
			if (left == null || left.terms().size() != 1 || left.constant().signum() != 0)
				return null;
			Map.Entry<PSSInst, BigInteger> t = left.terms().entrySet().iterator().next();
			List<PSSVal> list = PSSLinear.constantList(r.right, scope);
			if (!t.getValue().equals(BigInteger.ONE) || list == null)
				return null;
			return new Item(t.getKey(), list);
		}
		PSSLinear right = PSSLinear.of(PSSExpression.expecting(r.right, r.left, scope), scope, isVariable);
		if (left == null || right == null)
			return null;
		PSSLinear diff = PSSLinear.difference(left, right);
		if (diff.terms().isEmpty())
			return null;
		return new Item(r.op, diff);
	}

	private void addVar(PSSInst v) {
		if (!m_vars.contains(v))
			m_vars.add(v);
	}

	/** The variables of the comparisons, in the order they first appear. */
	public List<PSSInst> variables() {
		return m_vars;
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
				if (item.any != null) {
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

	/** The values of the domains of list, which is not empty, as ranges in ascending order. */
	private static PSSIntDomain union(List<PSSIntDomain> list) {
		if (list.size() == 1)
			return list.get(0);
		PSSIntDomain res = new PSSIntDomain();
		List<PSSVal> all = new ArrayList<PSSVal>();
		for (PSSIntDomain d : list)
			all.addAll(d.getValList());
		for (BigInteger[] r : ranges(all))
			res.addVal(r[0].equals(r[1]) ? new PSSIntVal(r[0]) : new PSSRangeVal(r[0], r[1]));
		return res;
	}

	/** True when a and b hold the same values. */
	private static boolean sameValues(PSSIntDomain a, PSSIntDomain b) {
		List<BigInteger[]> x = ranges(a.getValList()), y = ranges(b.getValList());
		if (x.size() != y.size())
			return false;
		for (int i = 0; i < x.size(); i++) {
			if (!x.get(i)[0].equals(y.get(i)[0]) || !x.get(i)[1].equals(y.get(i)[1]))
				return false;
		}
		return true;
	}

	/** The values of items as {min, max} ranges in ascending order that neither meet nor touch. */
	private static List<BigInteger[]> ranges(List<PSSVal> items) {
		List<BigInteger[]> all = new ArrayList<BigInteger[]>();
		for (PSSVal item : items) {
			all.add(new BigInteger[] { item.isRangeVal() ? item.getMin().toBigInteger() : item.toBigInteger(),
				item.isRangeVal() ? item.getMax().toBigInteger() : item.toBigInteger() });
		}
		all.sort((p, q) -> p[0].compareTo(q[0]));
		List<BigInteger[]> res = new ArrayList<BigInteger[]>();
		for (BigInteger[] r : all) {
			BigInteger[] last = res.isEmpty() ? null : res.get(res.size() - 1);
			if (last != null && r[0].compareTo(last[1].add(BigInteger.ONE)) <= 0)
				last[1] = last[1].max(r[1]);
			else
				res.add(r);
		}
		return res;
	}

	private boolean update(Map<PSSInst, PSSIntDomain> dom, PSSInst v, PSSIntDomain d) {
		if (d.isEmpty()) {
			m_empty = v;
			return true;
		}
		if (d.getText().equals(dom.get(v).getText()))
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

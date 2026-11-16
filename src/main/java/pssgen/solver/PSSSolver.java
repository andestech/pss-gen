package pssgen.solver;

import java.util.*;
import java.util.LinkedHashMap;

import pssgen.inst.PSSActionInst;
import pssgen.inst.PSSArrayInst;
import pssgen.inst.PSSBoolInst;
import pssgen.inst.PSSFlowRefInst;
import pssgen.inst.PSSIScalarInst;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSIntInst;
import pssgen.inst.PSSListInst;
import pssgen.inst.PSSStructInst;
import pssgen.util.PSSException;
import pssgen.util.PSSLog;
import pssgen.util.PSSMessage;
import pssgen.util.PSSRun;

public class PSSSolver {
	PSSInst m_inst;
	// PSSInst keys hash by identity. Insertion order keeps the order of the
	// -info domain lines and the variable that OVERCONSTRAINT names the same
	// on every JVM and every run.
	private LinkedHashMap<PSSInst, PSSConstraintList> m_inst_list;
	// The default and default disable constraints in the order they were added: those
	// of the solved action (its type, then the with block of its traversal) and those
	// of the struct types of the instances randomized with it.
	private final List<Default> m_defaults = new ArrayList<Default>();
	// The domain each field had before the solver first narrowed it, for
	// solveRetryThenPropagate to start each further attempt from the state before
	// solve(), and for solve() to start again after a draw that emptied a domain.
	private final LinkedHashMap<PSSInst, PSSDomain> m_saved_domains = new LinkedHashMap<PSSInst, PSSDomain>();
	// The rand lists met while the constraints were collected, with the flow object each
	// is part of. Their elements are registered only after pre_solve, which may still
	// change the size (expandRandomLists).
	private final List<PendingList> m_pending_lists = new ArrayList<PendingList>();
	// The rand lists whose elements this solve draws, in the order they were registered;
	// each is marked randomized until the solve ends (releaseRandomLists).
	private final LinkedHashSet<PSSListInst> m_randomized_lists = new LinkedHashSet<PSSListInst>();
	// The number of PSSException.failedDraw caught so far, and the last of them.
	private int m_failed_draws = 0;
	private PSSException m_failed_draw = null;

	public PSSSolver(PSSInst inst) {
		m_inst_list = new LinkedHashMap<PSSInst, PSSConstraintList>();
		m_inst = inst;
	}

	/** A rand list whose elements wait for registration, with the flow object it is part of. */
	private static final class PendingList {
		final PSSListInst list;
		final PSSStructInst flow_object;

		PendingList(PSSListInst list, PSSStructInst flow_object) {
			this.list = list;
			this.flow_object = flow_object;
		}
	}

	/** A default or default disable constraint with the context it is declared in. */
	private final class Default {
		/** the instance the names of the constraint resolve from */
		final PSSInst ctx;
		final PSSExpressionConstraint constraint;
		/** for a constraint of the type of a flow object or of a struct in it: the object */
		final PSSStructInst flow_object;
		/** the level of the context: of two constraints on one attribute the higher overrides */
		final int level;

		Default(PSSInst ctx, PSSExpressionConstraint constraint, PSSStructInst flow_object) {
			this.ctx = ctx;
			this.constraint = constraint;
			this.flow_object = flow_object;
			this.level = contextLevel(ctx);
		}

		boolean isDisable() {
			return constraint instanceof PSSDefaultDisableConstraint;
		}

		/** The attribute the hierarchical_id of the constraint names; for a flow object reference, the object. */
		PSSInst target() {
			PSSInst target = constraint.getExpression().getInsts(ctx).get(0);
			if (target instanceof PSSFlowRefInst && ((PSSFlowRefInst) target).isBound())
				return ((PSSFlowRefInst) target).getVar();
			return target;
		}
	}

	/**
	 * PSS 3.1 Section 13.1.11 d) 1): "A constraint from a higher-level containing
	 * context overrides one from a lower-level containing context." The solved action
	 * contains every instance it is solved with, flow objects included, whichever
	 * action their instance tree hangs them under, so it is the highest level. The
	 * other contexts of one attribute are the instances that hold it, each inside the
	 * next: the fewer containers a context has above it, the higher its level.
	 */
	private int contextLevel(PSSInst ctx) {
		if (ctx == m_inst)
			return Integer.MAX_VALUE;
		if (ctx instanceof PSSFlowRefInst)
			ctx = ((PSSFlowRefInst) ctx).getVar();
		int level = 0;
		// getContainer(): an array element has an owner, the array, and no parent
		for (PSSInst p = ctx.getContainer(); p != null; p = p.getContainer())
			level--;
		return level;
	}

	private void addDefaultConstraint(PSSInst inst, PSSConstraintList list, PSSStructInst flow_object) {
		for (int i = 0; i < list.size(); i++) {
			PSSConstraint c = list.get(i);
			if (!(c instanceof PSSExpressionConstraint)) {
				PSSMessage.Fatal("default constraint should be PSSExpressionConstraint class: < " + c.getClass().getSimpleName() + " >");
			}
			m_defaults.add(new Default(inst, (PSSExpressionConstraint) c, flow_object));
		}
	}

	/**
	 * Adds default and default disable constraints of the solved action. Within one
	 * instance a constraint added later overrides an earlier one: the constraints of
	 * the action type in source order (PSS 3.1 Section 13.1.11 d) 3), then those of the
	 * with block of the traversal, a higher-level context (d) 1).
	 */
	public void addDefaultConstraint (PSSInst inst, PSSConstraintList list) {
		addDefaultConstraint(inst, list, null);
	}

	void add(PSSInst inst, PSSConstraint constraint) {
		if (m_inst_list.containsKey(inst)) {
			PSSConstraintList c_list = m_inst_list.get(inst);
			c_list.add(constraint);
		} else {
			PSSConstraintList c_list = new PSSConstraintList();
			c_list.add(constraint);
			m_inst_list.put(inst, c_list);
		}
	}

	public void add(PSSInst inst, PSSConstraintList list) {
		for (int i = 0; i < list.size(); i++) {
			PSSConstraint c = list.get(i);
			add(inst, c);
		}
	}

	public void add(PSSInst inst) {
		addWithParts(inst, null);
	}

	/**
	 * @param flow_object the flow object inst is part of, or null
	 */
	private void addWithParts(PSSInst inst, PSSStructInst flow_object) {
		if (inst instanceof PSSStructInst) {
			PSSConstraintList c_list = inst.getTypeModel().getConstraintList();
			add(inst, c_list);
			if (inst.isRand()) {
				// PSS 3.1 Section 13.1.11 c): default constraints are for attributes that are
				// randomized, which the fields of a struct that is not rand are not.
				addDefaultConstraint(inst, ((PSSStructInst) inst).getTypeModel().getDefaultConstraint(), flow_object);
				addRandomized(inst.getInsts(), flow_object);
			}
		} else if (inst instanceof PSSFlowRefInst) {
			PSSConstraintList c_list = inst.getTypeModel().getConstraintList();
			add(inst, c_list);
			PSSInst object = ((PSSFlowRefInst) inst).getVar();
			if (object instanceof PSSStructInst) {
				PSSStructInst flow = (PSSStructInst) object;
				addDefaultConstraint(inst, flow.getTypeModel().getDefaultConstraint(), flow);
				addRandomized(flow.getInsts(), flow);
			} else if (object != null) {
				addRandomized(object.getInsts(), null);
			}
		} else if (inst instanceof PSSArrayInst) {
			if (inst.isRand())
				addRandomized(((PSSArrayInst) inst).elements(), flow_object);
		} else if (inst instanceof PSSListInst) {
			if (inst.isRand())
				m_pending_lists.add(new PendingList((PSSListInst) inst, flow_object));
		}
	}

	/**
	 * PSS 3.1 Section 7.9.3.4: a rand list is randomized with the size it has when the solve
	 * starts, so its elements are registered after pre_solve, which may set that size
	 * (Example 20). Each list is marked randomized, which fixes its size until
	 * {@link #releaseRandomLists()}. Registering an element may meet further rand lists (in
	 * a struct element, or the elements of a list of lists); they are expanded in the same
	 * loop. A list reached twice, through two references to one flow object, is expanded once.
	 */
	public void expandRandomLists() {
		for (int i = 0; i < m_pending_lists.size(); i++) {
			PendingList p = m_pending_lists.get(i);
			if (!m_randomized_lists.add(p.list))
				continue;
			p.list.markRandomized(true);
			addRandomized(p.list.elements(), p.flow_object);
		}
		m_pending_lists.clear();
	}

	/** Ends the fixed size of the lists {@link #expandRandomLists()} marked. */
	public void releaseRandomLists() {
		for (PSSListInst l : m_randomized_lists)
			l.markRandomized(false);
		m_randomized_lists.clear();
	}

	/**
	 * PSS 3.1 Sections 13.4.1.1 a) and 7.9.1: the rand struct fields of a rand struct
	 * or a flow object and the elements of a rand array or list are randomized with their
	 * container, so the constraints of their struct types hold for them too.
	 */
	private void addRandomized(List<PSSInst> parts, PSSStructInst flow_object) {
		for (PSSInst part : parts) {
			if (part.isRand())
				addWithParts(part, flow_object);
		}
	}

	/**
	 * The default value constraints in effect, in the order they were added (PSS 3.1
	 * Section 13.1.11 b), d) and e): of the constraints on one attribute, the one of
	 * the highest context level, and within a level the last one, decides. When it is
	 * a default value constraint it alone is in effect for the attribute; when it is
	 * a default disable constraint none is. A default disable constraint on an
	 * aggregate removes the default constraints on every attribute under it.
	 *
	 * The selection is made anew for each use, because a constraint counts only while
	 * the conditions of the if constraints around it hold.
	 *
	 * A condition or an attribute that names an element past the end of a rand list
	 * (PSSException.failedDraw) leaves it open whether the default applies, and to what.
	 * The values drawn cannot satisfy it then: with failDraw the exception is passed on
	 * and the draw fails; without, the default is left out and narrows no domain.
	 */
	private List<Default> effectiveDefaults(boolean failDraw) {
		if (m_defaults.isEmpty())
			return m_defaults;
		List<Default> active = new ArrayList<Default>();
		IdentityHashMap<Default, PSSInst> targets = new IdentityHashMap<Default, PSSInst>();
		for (Default d : m_defaults) {
			PSSInst target;
			try {
				if (!d.constraint.isActive(d.ctx))
					continue;
				target = d.target();
			} catch (RuntimeException e) {
				if (failDraw)
					throw e;
				failedDraw(e);
				continue;
			}
			if (!target.isRand()) {
				PSSMessage.Error("PSS 3.1 Section 13.1.11", (d.isDisable() ? "default disable" : "default")
					+ " constraint on a non-rand attribute: '" + target.getHierarchyId() + "'");
			}
			if (d.flow_object != null && !d.isDisable() && d.flow_object.isDefaultReleased(target))
				continue;
			active.add(d);
			targets.put(d, target);
		}

		// Lowest level first, so that each constraint acts on what the ones it overrides
		// left; the sort is stable and keeps the source order within a level.
		List<Default> ascending = new ArrayList<Default>(active);
		ascending.sort(Comparator.comparingInt((Default d) -> d.level));
		IdentityHashMap<PSSInst, Default> in_effect = new IdentityHashMap<PSSInst, Default>();
		for (Default d : ascending) {
			PSSInst target = targets.get(d);
			if (d.isDisable()) {
				Iterator<Map.Entry<PSSInst, Default>> it = in_effect.entrySet().iterator();
				while (it.hasNext()) {
					Map.Entry<PSSInst, Default> e = it.next();
					if (isUnder(e.getKey(), target)) {
						release(e.getValue(), e.getKey(), d);
						it.remove();
					}
				}
			} else {
				release(in_effect.put(target, d), target, d);
			}
		}

		active.removeIf(d -> in_effect.get(targets.get(d)) != d);
		return active;
	}

	/** True when inst is aggregate or an attribute under it, array elements included. */
	private static boolean isUnder(PSSInst inst, PSSInst aggregate) {
		for (PSSInst p = inst; p != null; p = p.getContainer()) {
			if (p == aggregate)
				return true;
		}
		return false;
	}

	/**
	 * Records on its flow object that the solved action has overridden or disabled the
	 * type default constraint old on attribute (see PSSStructInst.releaseDefault).
	 */
	private void release(Default old, PSSInst attribute, Default by) {
		if (old != null && old.flow_object != null && by.ctx == m_inst)
			old.flow_object.releaseDefault(attribute);
	}

	void reduceDefaultDomain () {
		for (Default d : effectiveDefaults(false)) {
			// Get random variable from syntax: (default hierarchical_id '==' constant_expression ';')
			PSSInst def_inst = d.target();

			// Assign domain of the random variable as default constraint
			PSSDomainMap def_map;
			try {
				def_map = d.constraint.deduceDomain(d.ctx);
			} catch (RuntimeException e) {
				failedDraw(e);
				continue;
			}
			PSSDomain def_domain = def_map.getMap().get(def_inst);
			saveDomain(def_inst);
			def_inst.assignDomain(def_domain);
		}
	}

	/**
	 * The constraints of each instance with its default constraints that apply:
	 * PSS 3.1 Section 13.1.11 a) gives a default "the same semantics as the
	 * corresponding equality constraint", so it narrows domains as one does, and a
	 * conflict with another constraint empties a domain (a contradiction).
	 */
	private LinkedHashMap<PSSInst, PSSConstraintList> withDefaults() {
		LinkedHashMap<PSSInst, PSSConstraintList> res = new LinkedHashMap<PSSInst, PSSConstraintList>();
		for (Map.Entry<PSSInst, PSSConstraintList> e : m_inst_list.entrySet()) {
			PSSConstraintList c_list = new PSSConstraintList();
			for (int i = 0; i < e.getValue().size(); i++)
				c_list.add(e.getValue().get(i));
			res.put(e.getKey(), c_list);
		}
		for (Default d : effectiveDefaults(false))
			res.computeIfAbsent(d.ctx, k -> new PSSConstraintList()).add(d.constraint);
		return res;
	}

	void reduceDomain() {
		PSSDomainMap result = new PSSDomainMap();

		// Deduce domain by constraint
		LinkedHashMap<PSSInst, PSSConstraintList> constraints = withDefaults();
		for (PSSInst inst : constraints.keySet()) {
			PSSConstraintList c_list = constraints.get(inst);

			for (int i = 0; i < c_list.size(); i++) {
				PSSConstraint c = c_list.get(i);
				PSSDomainMap d_map = deduce(c, inst);
				if (d_map != null) {
					result = result.join(d_map);
				}
			}

		}

		LinkedHashMap<PSSInst, PSSDomain> map = result.getMap();
		for (PSSInst var : map.keySet()) {
			PSSDomain domain = map.get(var);
			saveDomain(var);
			var.assignDomain(domain);
			m_inst.run().log().Info(var.getId() + " domain: " + domain.getText());
		}
	}

	public boolean validate () {
		// Validate default constraint (PSS 3.1 Section 13.1.11 a): "The equality shall hold")
		List<Default> defaults;
		try {
			defaults = effectiveDefaults(true);
		} catch (RuntimeException e) {
			failedDraw(e);
			return false;
		}
		for (Default d : defaults) {
			if (holds(d.constraint, d.ctx) == false) return false;
		}

		// Validate constraint
		for (PSSInst item : m_inst_list.keySet()) {
			PSSConstraintList c_list = m_inst_list.get(item);
			for (int i = 0; i < c_list.size(); i++) {
				if (holds(c_list.get(i), item) == false) return false;
			}
		}
		return true;
	}

	/**
	 * c.deduceDomain(inst), or null when c rejects the values drawn so far (see
	 * PSSException.failedDraw): such a constraint narrows no domain in this draw.
	 */
	private PSSDomainMap deduce(PSSConstraint c, PSSInst inst) {
		try {
			return c.deduceDomain(inst);
		} catch (RuntimeException e) {
			failedDraw(e);
			return null;
		}
	}

	/** c.validate(inst); false when c rejects the values drawn (see PSSException.failedDraw). */
	private boolean holds(PSSConstraint c, PSSInst inst) {
		try {
			return c.validate(inst);
		} catch (RuntimeException e) {
			failedDraw(e);
			return false;
		}
	}

	/**
	 * Takes e as the rejection of the values drawn when it is a PSSException.failedDraw,
	 * and records it; throws e otherwise.
	 */
	private void failedDraw(RuntimeException e) {
		if (!PSSException.isFailedDraw(e))
			throw e;
		m_failed_draws++;
		m_failed_draw = (PSSException) e;
	}

	/**
	 * Draws every field, narrows the domains by the values drawn and draws again until
	 * all constraints hold.
	 *
	 * A domain that reduceDomain() empties is empty for the values of this draw only:
	 * a comparison narrows one field by the value drawn for the other. PSS 3.1 Section
	 * 13 makes the constraints "determine the legal value space", so such a draw is no
	 * contradiction in the model. With emptyIsFailedDraw it counts as a failed draw and
	 * the next draw starts from the domains before solve(); without, it ends solve()
	 * with OVERCONSTRAINT.
	 */
	int solve(boolean emptyIsFailedDraw) {
		int retry = 0;
		boolean open;

		reduceDefaultDomain();

		do {
			m_inst.randomize();
			open = true;
			try {
				reduceDomain();	// reduce domain with constraints
			} catch (PSSException e) {
				if (!emptyIsFailedDraw || !isEmptyDomain(e))
					throw e;
				restoreSavedDomains();
				reduceDefaultDomain();
				open = false;
			}
			m_inst.run().random().limitRetry(++retry);
		} while (!open || validate() == false);

		return retry;
	}

	private void saveDomain(PSSInst inst) {
		if (!m_saved_domains.containsKey(inst)) {
			m_saved_domains.put(inst, inst.getDomain());
		}
	}

	/** Gives every field whose domain a solve narrowed the domain it had before. */
	public void restoreSavedDomains() {
		for (Map.Entry<PSSInst, PSSDomain> d : m_saved_domains.entrySet()) {
			d.getKey().restoreDomain(d.getValue());
		}
	}

	/**
	 * The default solver, up to three attempts, each from the domains the fields had
	 * before the first: solve() ending at the first empty domain; when it gives up
	 * (randomize fail or an empty domain), solvePropagate(); and when the draws of that
	 * run out after solve() ended at an empty domain, solve() again with an empty
	 * domain as a failed draw. The order keeps the output of every model that an
	 * earlier attempt solves: a model that solve() solves gets exactly the output of
	 * solve(). When all give up, the failure of the first attempt is reported; when
	 * every draw of solvePropagate() fails on an element past the end of a rand list,
	 * its PSS 3.1 Section 13.4.2 error ends the solve instead (see drawPropagated).
	 *
	 * @return the number of draws of the attempt that succeeded
	 */
	public int solveRetryThenPropagate() {
		try {
			return solve(false);
		} catch (PSSException e) {
			if (!givesUp(e))
				throw e;
			restoreSavedDomains();
			m_inst.run().log().Info("retry solver: " + e.getMessage() + "; solving again with -solver propagate");
			LinkedHashMap<PSSInst, PSSIntDomain> base = new LinkedHashMap<PSSInst, PSSIntDomain>();
			PSSPropagator prop;
			try {
				prop = narrowBeforeDraws(base);
			} catch (PSSException proven) {
				// No draw is involved: no values satisfy the constraints.
				throw givesUp(proven) ? raisedNow(e) : proven;
			}
			try {
				return drawPropagated(prop, base);
			} catch (PSSException e2) {
				if (!givesUp(e2))
					throw e2;
				if (!isEmptyDomain(e))
					throw raisedNow(e);
				restoreSavedDomains();
				m_inst.run().log().Info("propagate solver: " + e2.getMessage()
					+ "; solving again with -solver retry, an empty domain being a failed draw");
				try {
					return solve(true);
				} catch (PSSException e3) {
					throw givesUp(e3) ? raisedNow(e) : e3;
				}
			}
		}
	}

	/**
	 * e to throw after later messages: a PSS-ERROR is stamped again, so that its time
	 * follows theirs.
	 */
	private static RuntimeException raisedNow(PSSException e) {
		return e.getID() == null ? e : PSSException.error(e.getID(), e.getMessage(), System.currentTimeMillis());
	}

	/** True for the failures that end a solver without a fault in the model: no value found. */
	public static boolean givesUp(PSSException e) {
		return isEmptyDomain(e) || (e.getID() == null && "randomize fail".equals(e.getMessage()));
	}

	/** True for the failure that assignDomain() raises for an empty domain. */
	private static boolean isEmptyDomain(PSSException e) {
		return "OVERCONSTRAINT".equals(e.getID());
	}

	/**
	 * Solves with -solver propagate: narrows the domains of the variables of linear
	 * comparisons (PSSPropagator) before the first draw, draws them one by one from
	 * what the values drawn so far leave, and after a failed check re-draws only the
	 * variables of the violated constraints.
	 *
	 * @return the number of draws
	 */
	public int solvePropagate() {
		LinkedHashMap<PSSInst, PSSIntDomain> base = new LinkedHashMap<PSSInst, PSSIntDomain>();
		PSSPropagator prop = narrowBeforeDraws(base);
		return drawPropagated(prop, base);
	}

	/**
	 * The part of solvePropagate() before the first draw: fills base with the narrowed
	 * domain of every variable of the comparisons and assigns it. An empty domain here
	 * follows from the constraints alone and is reported as OVERCONSTRAINT.
	 */
	private PSSPropagator narrowBeforeDraws(LinkedHashMap<PSSInst, PSSIntDomain> base) {
		PSSRun run = m_inst.run();

		// Default value constraints, as solve() applies them; PSSPropagator then
		// narrows every variable by its hard and default comparisons together.
		reduceDefaultDomain();

		PSSPropagator prop = new PSSPropagator(withDefaults(), this::isDrawnScalar);
		for (PSSInst v : prop.variables()) {
			base.put(v, (PSSIntDomain) v.getInitDomain());
		}
		if (!prop.narrow(base)) {
			prop.emptyVariable().assignDomain(new PSSIntDomain());	// reports OVERCONSTRAINT
		}
		for (PSSInst v : prop.variables()) {
			saveDomain(v);
			v.assignDomain(base.get(v));
			run.log().Info(v.getId() + " domain: " + base.get(v).getText());
		}
		return prop;
	}

	/**
	 * The draws of solvePropagate(), from the domains of narrowBeforeDraws().
	 *
	 * A domain that deduceOtherDomains() empties is empty for the values of this draw
	 * only, as in solve(): the draw has failed, the variables that PSSPropagator does
	 * not handle get back the domains they had before the first draw, and everything
	 * is drawn again. When the draws run out, the OVERCONSTRAINT of the last such draw
	 * is the failure reported, as it names a variable.
	 *
	 * PSS 3.1 Section 13.4.2: when every draw has failed on an element past the end of
	 * a rand list (PSSException.failedDraw), no values in the domains that the
	 * comparisons leave put that element in range, and the error of the last draw is
	 * reported instead. A draw fails so when the check of its values (violatedVariables)
	 * meets such an element, whether or not the draw also emptied a domain.
	 */
	private int drawPropagated(PSSPropagator prop, LinkedHashMap<PSSInst, PSSIntDomain> base) {
		PSSRun run = m_inst.run();
		LinkedHashMap<PSSInst, PSSDomain> others = new LinkedHashMap<PSSInst, PSSDomain>();
		PSSException empty = null;	// of the last draw that emptied a domain
		PSSException past_end = null;	// of the last draw, while no draw was in range
		boolean in_range = false;

		int retry = 0;
		Set<PSSInst> redraw = null;	// null: everything
		do {
			try {
				run.random().limitRetry(++retry);
			} catch (PSSException e) {
				if (!in_range && past_end != null)
					throw raisedNow(past_end);
				throw empty != null ? raisedNow(empty) : e;
			}
			if (redraw == null) {
				m_inst.randomize();
			}
			// Fields that are not variables (in other actions, flow objects) count with
			// their current values, which a full draw may have changed.
			draw(new PSSPropagator(withDefaults(), this::isDrawnScalar), base, redraw);
			// The check of the values drawn meets an element past the end in any constraint
			// (see pastEndAfter); deduceOtherDomains below may also evaluate operands that
			// the check skipped.
			int failed_draws = m_failed_draws;
			redraw = violatedVariables();
			PSSException past_end_here = m_failed_draws != failed_draws ? m_failed_draw : null;
			if (redraw == null || !redraw.isEmpty()) {
				try {
					deduceOtherDomains(prop.variables(), others);
				} catch (PSSException e) {
					if (!isEmptyDomain(e))
						throw e;
					for (Map.Entry<PSSInst, PSSDomain> d : others.entrySet()) {
						// An array element that an earlier draw reached through a random
						// index was first narrowed from its domain of that draw.
						PSSDomain start = base.get(d.getKey());
						d.getKey().restoreDomain(start != null ? start : d.getValue());
					}
					empty = e;
					redraw = null;
				}
			}
			if (past_end_here == null)
				in_range = true;
			else
				past_end = past_end_here;
		} while (redraw == null || !redraw.isEmpty());

		for (PSSInst v : prop.variables()) {
			v.assignDomain(base.get(v));
		}
		return retry;
	}

	/**
	 * Draws the variables of redraw (all when null): those of the comparisons in their
	 * order, each from its base domain narrowed by the values of the variables before
	 * it and of the variables that keep their value; the others with randomize().
	 */
	private void draw(PSSPropagator prop, Map<PSSInst, PSSIntDomain> base, Set<PSSInst> redraw) {
		LinkedHashMap<PSSInst, PSSIntDomain> dom = new LinkedHashMap<PSSInst, PSSIntDomain>();
		for (PSSInst v : prop.variables()) {
			boolean keep = redraw != null && !redraw.contains(v);
			// An array element reached through a random index is a variable only for
			// the index values of this draw; it starts from its full domain.
			PSSIntDomain b = base.computeIfAbsent(v, k -> (PSSIntDomain) k.getInitDomain());
			dom.put(v, keep ? PSSPropagator.single(v.toVal().toBigInteger()) : b);
		}
		boolean open = prop.narrow(dom);
		for (PSSInst v : prop.variables()) {
			if (redraw != null && !redraw.contains(v)) {
				continue;
			}
			// After a dead end the remaining variables come from their base domains;
			// the check then fails and the next round draws them again.
			saveDomain(v);
			v.assignDomain(open ? dom.get(v) : base.get(v));
			v.randomize();
			if (open) {
				dom.put(v, PSSPropagator.single(v.toVal().toBigInteger()));
				open = prop.narrow(dom);
			}
		}
		if (redraw != null) {
			for (PSSInst v : redraw) {
				if (!prop.variables().contains(v)) {
					v.randomize();
				}
			}
		}
	}

	/**
	 * Gives the variables that PSSPropagator does not handle (strings, enums, fields
	 * only in if or foreach constraints, ...) the domains that the constraints leave
	 * with the values drawn so far, as solve() does for every variable. before keeps
	 * the domain that each of them had when it was first narrowed here.
	 */
	private void deduceOtherDomains(List<PSSInst> propagated, Map<PSSInst, PSSDomain> before) {
		PSSDomainMap result = new PSSDomainMap();
		LinkedHashMap<PSSInst, PSSConstraintList> constraints = withDefaults();
		for (PSSInst inst : constraints.keySet()) {
			PSSConstraintList c_list = constraints.get(inst);
			for (int i = 0; i < c_list.size(); i++) {
				PSSDomainMap d_map = deduce(c_list.get(i), inst);
				if (d_map != null) {
					result = result.join(d_map);
				}
			}
		}
		for (Map.Entry<PSSInst, PSSDomain> e : result.getMap().entrySet()) {
			if (!propagated.contains(e.getKey())) {
				saveDomain(e.getKey());
				before.putIfAbsent(e.getKey(), e.getKey().getDomain());
				e.getKey().assignDomain(e.getValue());
			}
		}
	}

	/**
	 * The variables of the constraints that do not hold: empty when all hold, null
	 * when a violated constraint names no variable that can be drawn alone.
	 */
	private Set<PSSInst> violatedVariables() {
		Set<PSSInst> res = new LinkedHashSet<PSSInst>();
		// A failedDraw: the paths of a constraint cannot be resolved with the values drawn,
		// so no variable of it is known to be wrong alone.
		List<Default> defaults;
		try {
			defaults = effectiveDefaults(true);
		} catch (RuntimeException e) {
			failedDraw(e);
			return null;
		}
		for (Default d : defaults) {
			if (!holds(d.constraint, d.ctx)) res.add(d.target());
		}
		for (PSSInst item : m_inst_list.keySet()) {
			PSSConstraintList c_list = m_inst_list.get(item);
			for (int i = 0; i < c_list.size(); i++) {
				PSSConstraint c = c_list.get(i);
				try {
					if (c.validate(item)) continue;
				} catch (RuntimeException e) {
					failedDraw(e);
					return null;
				}
				if (!(c instanceof PSSExpressionConstraint)) return pastEndAfter(item, i);
				boolean any = false;
				List<PSSInst> insts;
				try {
					// also the operands that the evaluation skipped, as in 'x < 2 && l[x] == 5';
					// the draw is rejected by the evaluated operands, not by such an element
					insts = ((PSSExpressionConstraint) c).getExpression().getInsts(item);
				} catch (RuntimeException e) {
					if (!PSSException.isFailedDraw(e))
						throw e;
					return pastEndAfter(item, i);
				}
				for (PSSInst v : insts) {
					if (isDrawn(v)) {
						res.add(v);
						any = true;
					}
				}
				if (!any) return pastEndAfter(item, i);
			}
		}
		return res;
	}

	/**
	 * null, for violatedVariables(): the i-th constraint of item rejects the draw and
	 * names no variable to draw alone. With rand lists in the solve, the constraints
	 * after it are evaluated as well, so that an element past the end of a rand list in
	 * them fails this draw too (see drawPropagated). The draw is rejected already, so
	 * their warnings and any other exception of theirs are left to a draw that reaches
	 * them.
	 */
	private Set<PSSInst> pastEndAfter(PSSInst item, int i) {
		if (m_randomized_lists.isEmpty())
			return null;
		PSSLog log = m_inst.run().log();
		boolean muted = log.muteWarnings(true);
		try {
			boolean after = false;
			for (PSSInst inst : m_inst_list.keySet()) {
				int j = 0;
				if (inst == item) {
					after = true;
					j = i + 1;
				}
				if (!after) continue;
				PSSConstraintList c_list = m_inst_list.get(inst);
				for (; j < c_list.size(); j++) {
					try {
						c_list.get(j).validate(inst);
					} catch (RuntimeException e) {
						if (PSSException.isFailedDraw(e))
							failedDraw(e);
					}
				}
			}
		} finally {
			log.muteWarnings(muted);
		}
		return null;
	}

	/**
	 * True when m_inst.randomize() draws v: a random scalar whose containers up to the
	 * solved action, array elements and arrays included, are random too (a field of a
	 * non-random struct keeps its value, a field of a sub-action is drawn when that
	 * action is solved).
	 */
	private boolean isDrawn(PSSInst v) {
		if (!(v instanceof PSSIScalarInst) || !v.isRandomable())
			return false;
		for (PSSInst p = v.getContainer(); p != null; p = p.getContainer()) {
			if (p == m_inst)
				return true;
			if (p instanceof PSSActionInst || !p.isRandomable())
				return false;
		}
		return false;
	}

	/** isDrawn for the int, bit and bool fields, the variables of PSSPropagator */
	private boolean isDrawnScalar(PSSInst v) {
		return (v instanceof PSSIntInst || v instanceof PSSBoolInst) && isDrawn(v);
	}

	public final LinkedHashMap<PSSInst, PSSConstraintList> getInstList() {
		return m_inst_list;
	}
}

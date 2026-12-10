package pssgen.solver;

import java.util.*;

import pssgen.inst.PSSArrayInst;
import pssgen.inst.PSSBoolInst;
import pssgen.inst.PSSFlowRefInst;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSIntInst;
import pssgen.inst.PSSListInst;
import pssgen.inst.PSSStringInst;
import pssgen.inst.PSSStructInst;

/**
 * A default or default disable constraint with the context it is declared in, and the
 * precedence rules that select the ones in effect (PSS 3.1 Section 13.1.11 b), d), e)).
 */
final class PSSDefault {
	/** the instance the names of the constraint resolve from */
	final PSSInst ctx;
	final PSSExpressionConstraint constraint;
	/**
	 * for a constraint of the type of a flow object or of a struct in it, or of an action
	 * that names an attribute of the object through its reference: the object
	 */
	final PSSStructInst flow_object;
	/**
	 * for a constraint of an action that names an attribute of a flow object through one
	 * of its references, when the action is not the one solved: that reference
	 */
	final PSSFlowRefInst via;
	/** the level of the context: of two constraints on one attribute the higher overrides */
	final int level;
	/** for the part of a constraint on an aggregate that one scalar attribute takes (see part): that attribute */
	private final PSSInst m_part;

	PSSDefault(PSSInst ctx, PSSExpressionConstraint constraint, PSSStructInst flow_object, PSSFlowRefInst via,
			int level) {
		this(ctx, constraint, flow_object, via, level, null);
	}

	private PSSDefault(PSSInst ctx, PSSExpressionConstraint constraint, PSSStructInst flow_object, PSSFlowRefInst via,
			int level, PSSInst part) {
		this.ctx = ctx;
		this.constraint = constraint;
		this.flow_object = flow_object;
		this.via = via;
		this.level = level;
		this.m_part = part;
	}

	/**
	 * PSS 3.1 Section 13.1.11 e): this default value constraint, on an aggregate, as it
	 * applies to attribute, one of "the rand scalar attributes it comprises".
	 */
	PSSDefault part(PSSInst attribute) {
		return new PSSDefault(ctx, new PSSDefaultPart(constraint, attribute), flow_object, via, level, attribute);
	}

	/**
	 * The rand scalar attributes that target comprises (PSS 3.1 Section 13.1.11 e)): the
	 * elements of a rand array or list and the rand fields of a struct, down to the
	 * integer, Boolean, enumeration and string ones. Empty when target is such an
	 * attribute itself, or comprises none.
	 */
	static List<PSSInst> scalarsOf(PSSInst target) {
		List<PSSInst> res = new ArrayList<PSSInst>();
		if (target instanceof PSSArrayInst || target instanceof PSSListInst || target instanceof PSSStructInst)
			addScalars(target, res);
		return res;
	}

	/** The elements of an array or a list or the fields of a struct; null for another attribute. */
	static List<PSSInst> partsOf(PSSInst inst) {
		return inst instanceof PSSArrayInst ? ((PSSArrayInst) inst).elements()
			: inst instanceof PSSListInst ? ((PSSListInst) inst).elements()
			: inst instanceof PSSStructInst ? inst.getInsts() : null;
	}

	private static void addScalars(PSSInst inst, List<PSSInst> res) {
		List<PSSInst> parts = partsOf(inst);
		if (parts == null) {
			if (inst instanceof PSSIntInst || inst instanceof PSSBoolInst || inst instanceof PSSStringInst)
				res.add(inst);
			return;
		}
		for (PSSInst part : parts) {
			if (part.isRand())
				addScalars(part, res);
		}
	}

	boolean isDisable() {
		return constraint instanceof PSSDefaultDisableConstraint;
	}

	/** The attribute the hierarchical_id of the constraint names; for a flow object reference, the object. */
	PSSInst target() {
		if (m_part != null)
			return m_part;
		PSSInst target = constraint.getExpression().getInsts(ctx).get(0);
		if (target instanceof PSSFlowRefInst && ((PSSFlowRefInst) target).isBound())
			return ((PSSFlowRefInst) target).getVar();
		return target;
	}

	/**
	 * The level of a context other than the action whose constraints name attributes
	 * through it (which is the highest, Integer.MAX_VALUE): the contexts of one attribute
	 * are the instances that hold it, each inside the next, and the fewer containers a
	 * context has above it, the higher its level (PSS 3.1 Section 13.1.11 d) 1)).
	 */
	static int depthLevel(PSSInst ctx) {
		if (ctx instanceof PSSFlowRefInst)
			ctx = ((PSSFlowRefInst) ctx).getVar();
		int level = 0;
		// getContainer(): an array element has an owner, the array, and no parent
		for (PSSInst p = ctx.getContainer(); p != null; p = p.getContainer())
			level--;
		return level;
	}

	/**
	 * The constraints of group that are in effect: of the constraints on one attribute,
	 * the one of the highest context level, and within a level the last one, decides.
	 * When it is a default value constraint it alone is in effect for the attribute; when
	 * it is a default disable constraint none is. A default disable constraint on an
	 * aggregate removes the default constraints on every attribute under it.
	 *
	 * @param group   active constraints, in the order they were declared within each level
	 * @param targets the attribute of each of them
	 * @return the constraints of group in effect
	 */
	static Set<PSSDefault> inEffect(List<PSSDefault> group, Map<PSSDefault, PSSInst> targets) {
		// Lowest level first, so that each constraint acts on what the ones it overrides
		// left; the sort is stable and keeps the source order within a level.
		List<PSSDefault> ascending = new ArrayList<PSSDefault>(group);
		ascending.sort(Comparator.comparingInt((PSSDefault d) -> d.level));
		IdentityHashMap<PSSInst, PSSDefault> in_effect = new IdentityHashMap<PSSInst, PSSDefault>();
		for (PSSDefault d : ascending) {
			PSSInst target = targets.get(d);
			if (d.isDisable())
				in_effect.keySet().removeIf(attribute -> isUnder(attribute, target));
			else
				in_effect.put(target, d);
		}
		Set<PSSDefault> res = Collections.newSetFromMap(new IdentityHashMap<PSSDefault, Boolean>());
		res.addAll(in_effect.values());
		return res;
	}

	/** True when inst is aggregate or an attribute under it, array elements included. */
	static boolean isUnder(PSSInst inst, PSSInst aggregate) {
		for (PSSInst p = inst; p != null; p = p.getContainer()) {
			if (p == aggregate)
				return true;
		}
		return false;
	}
}

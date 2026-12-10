package pssgen.solver;

import java.math.BigInteger;
import java.util.*;
import java.util.LinkedHashMap;

import pssgen.expr.PSSExpression;
import pssgen.expr.PSSLinear;
import pssgen.expr.PSSPathReads;
import pssgen.expr.PSSPrimaryExpression;
import pssgen.inst.PSSActionInst;
import pssgen.inst.PSSArrayInst;
import pssgen.inst.PSSBoolInst;
import pssgen.inst.PSSEnumInst;
import pssgen.inst.PSSFlowRefInst;
import pssgen.inst.PSSIAggregate;
import pssgen.inst.PSSIScalarInst;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSIntInst;
import pssgen.inst.PSSListInst;
import pssgen.inst.PSSStructInst;
import pssgen.util.PSSException;
import pssgen.util.PSSLog;
import pssgen.util.PSSMessage;
import pssgen.util.PSSRandom;
import pssgen.util.PSSRun;
import pssgen.value.PSSIntVal;
import pssgen.value.PSSVal;

public class PSSSolver {
	PSSInst m_inst;
	// PSSInst keys hash by identity. Insertion order keeps the order of the
	// -info domain lines and the variable that OVERCONSTRAINT names the same
	// on every JVM and every run.
	private LinkedHashMap<PSSInst, PSSConstraintList> m_inst_list;
	// The default and default disable constraints in the order they were added: those
	// of the solved action (its type, then the with block of its traversal), those of
	// the struct types of the instances randomized with it, flow objects included, and
	// those of the other actions that name an attribute of such a flow object through a
	// reference to it (see addReferenceDefaults).
	private final List<PSSDefault> m_defaults = new ArrayList<PSSDefault>();
	/** per default value constraint on an aggregate and scalar attribute of it, its part for that attribute */
	private final IdentityHashMap<PSSDefault, IdentityHashMap<PSSInst, PSSDefault>> m_default_parts =
		new IdentityHashMap<PSSDefault, IdentityHashMap<PSSInst, PSSDefault>>();
	// The flow objects whose other references addReferenceDefaults has visited.
	private final Set<PSSStructInst> m_flow_objects = Collections.newSetFromMap(new IdentityHashMap<PSSStructInst, Boolean>());
	// For a reference whose action-level defaults are those of an earlier reference to the
	// same object, the same context-free constraints (see contextFree): that earlier
	// reference, whose defaults alone are added and stand for both.
	private final IdentityHashMap<PSSFlowRefInst, PSSFlowRefInst> m_same_as = new IdentityHashMap<PSSFlowRefInst, PSSFlowRefInst>();
	// The references to each flow object that take part in the scenario, made with its
	// defaults (addReferenceDefaults): nothing traverses or binds during a solve, and a
	// solve after a restart has a solver of its own.
	private final IdentityHashMap<PSSStructInst, ObjectRefs> m_object_refs = new IdentityHashMap<PSSStructInst, ObjectRefs>();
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
	// The flow objects that an input of the solved action reads unchanged (see
	// PSSFlowRefInst.isFixed): the solve draws none of their fields and narrows no
	// domain of them.
	private final Set<PSSStructInst> m_fixed = Collections.newSetFromMap(new IdentityHashMap<PSSStructInst, Boolean>());
	/**
	 * The bit-selects and part-selects that the constraints of the last deduceOtherDomains()
	 * leave the variables of PSSPropagator, which handles no selected bits: draw() draws
	 * such a variable with these bits.
	 */
	private final IdentityHashMap<PSSInst, PSSIntDomain> m_selected = new IdentityHashMap<PSSInst, PSSIntDomain>();
	// The number of PSSException.failedDraw caught so far, and the last of them.
	private int m_failed_draws = 0;
	private PSSException m_failed_draw = null;
	/** the message of the failure that ends a solve out of draws (PSSRandom.limitRetry) */
	private static final String RANDOMIZE_FAIL = "randomize fail";
	/** the ID of the error that reports such a solve (see noValues) */
	public static final String RANDOMIZE = "RANDOMIZE";
	// For the attempt that ran out of draws: the text and the location ("file:line:col: "
	// or "") of the constraint that its last draw checked does not satisfy; null when none is
	// known.
	private String m_rejection = null;
	private String m_rejection_where = null;
	// What the check of the last draw (validate, violatedVariables) found not to hold
	// first: a default value constraint, or else a constraint.
	private PSSDefault m_unmet_default = null;
	private PSSConstraint m_unmet = null;
	// The constraint of m_inst_list that holds m_unmet and the instance it is evaluated on;
	// and, for the attempt that ran out of draws, the random field of a containing action
	// that such a constraint of the with block of the traversal reads (see heldField).
	private PSSConstraint m_unmet_whole = null;
	private PSSInst m_unmet_item = null;
	private PSSInst m_rejection_held = null;
	// The member constraint of the action that holds the handle the solved action is a
	// traversal of, when m_rejection_held is a random field of that action that it reads
	// (see PSSHandleComp.heldRandom); null otherwise.
	private PSSConstraint m_rejection_member = null;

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
		return PSSDefault.depthLevel(ctx);
	}

	private void addDefaultConstraint(PSSInst inst, PSSConstraintList list, PSSStructInst flow_object) {
		for (int i = 0; i < list.size(); i++) {
			PSSConstraint c = list.get(i);
			if (!(c instanceof PSSExpressionConstraint)) {
				PSSMessage.Fatal("default constraint should be PSSExpressionConstraint class: < " + c.getClass().getSimpleName() + " >");
			}
			m_defaults.add(new PSSDefault(inst, (PSSExpressionConstraint) c, flow_object, null, contextLevel(inst)));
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
		} else if (inst instanceof PSSFlowRefInst && ((PSSFlowRefInst) inst).isFixed()) {
			// its object keeps the values of the solve that made them, which the constraints
			// of the solved action read as values
			PSSInst object = ((PSSFlowRefInst) inst).getVar();
			if (object instanceof PSSStructInst)
				m_fixed.add((PSSStructInst) object);
		} else if (inst instanceof PSSFlowRefInst) {
			PSSConstraintList c_list = inst.getTypeModel().getConstraintList();
			add(inst, c_list);
			PSSInst object = ((PSSFlowRefInst) inst).getVar();
			if (object instanceof PSSStructInst) {
				PSSStructInst flow = (PSSStructInst) object;
				addDefaultConstraint(inst, flow.getTypeModel().getDefaultConstraint(), flow);
				addRandomized(flow.getInsts(), flow);
				addReferenceDefaults(flow);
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
	 * PSS 3.1 Section 13.1.11 h): the defaults that apply to flow through each of its
	 * references hold in every solve that randomizes it. Adds the default constraints
	 * of the other actions that refer to flow and name an attribute of it through their
	 * reference, the action being the highest-level context of that reference. Only the
	 * actions that take part in the scenario count: those traversed and those a
	 * traversal list holds; an action handle that no traversal statement has reached
	 * does not.
	 */
	private void addReferenceDefaults(PSSStructInst flow) {
		if (!m_flow_objects.add(flow))
			return;
		ObjectRefs o = new ObjectRefs();
		m_object_refs.put(flow, o);
		// the defaults of the actions of one type through their references of one name,
		// when no with block adds any (see TypeRef)
		HashMap<TypeRef, List<PSSExpressionConstraint>> of_type = new HashMap<TypeRef, List<PSSExpressionConstraint>>();
		// per list of defaults met, the key of its constraints when they are context-free
		// (see contextFree), else NOT_SHARED
		IdentityHashMap<List<PSSExpressionConstraint>, Object> share_keys = new IdentityHashMap<List<PSSExpressionConstraint>, Object>();
		// the first reference with each key
		HashMap<Object, PSSFlowRefInst> first = new HashMap<Object, PSSFlowRefInst>();
		// the last entry of of_type used: the references of one object mostly belong to
		// actions of one type
		Object last_type = null;
		String last_name = null;
		List<PSSExpressionConstraint> last_list = null;
		for (PSSFlowRefInst ref : flow.getReferences()) {
			if (!inScenario(ref))
				continue;
			if (ref.getParent() == m_inst) {
				o.keys.add(ref);
				continue;
			}
			PSSActionInst action = (PSSActionInst) ref.getParent();
			List<PSSExpressionConstraint> list;
			if (action.getDefaultConstraintList().size() != 0) {
				list = PSSFlowDefaults.actionDefaults(action, ref);
			} else if (action.getTypeDecl() == last_type && ref.getId().equals(last_name)) {
				list = last_list;
			} else {
				list = of_type.computeIfAbsent(new TypeRef(action, ref), k -> PSSFlowDefaults.actionDefaults(action, ref));
				last_type = action.getTypeDecl();
				last_name = ref.getId();
				last_list = list;
			}
			if (list.isEmpty()) {
				o.plain = true;
				continue;
			}
			Object key = share_keys.computeIfAbsent(list, l -> {
				if (!contextFree(l))
					return NOT_SHARED;
				List<Identity> ids = new ArrayList<Identity>();
				for (PSSExpressionConstraint c : l)
					ids.add(new Identity(c));
				return ids;
			});
			if (key != NOT_SHARED) {
				PSSFlowRefInst earlier = first.putIfAbsent(key, ref);
				if (earlier != null) {
					m_same_as.put(ref, earlier);
					continue;
				}
			}
			for (PSSExpressionConstraint c : list)
				m_defaults.add(new PSSDefault(action, c, flow, ref, Integer.MAX_VALUE));
			o.keys.add(ref);
		}
	}

	private static final Object NOT_SHARED = new Object();

	/**
	 * The type of an action with the name of one of its references. Without a with block,
	 * the defaults that PSSFlowDefaults.actionDefaults gives for two actions of one type
	 * through their references of one name are the same constraints: those of the type
	 * whose hierarchical_id starts with that name (PSSFlowDefaults.through), which names
	 * the same field in the scope of each.
	 */
	private static final class TypeRef {
		private final Object type;
		private final String ref;

		TypeRef(PSSActionInst action, PSSFlowRefInst ref) {
			this.type = action.getTypeDecl();
			this.ref = ref.getId();
		}

		@Override
		public boolean equals(Object x) {
			return x instanceof TypeRef && ((TypeRef) x).type == type && ((TypeRef) x).ref.equals(ref);
		}

		@Override
		public int hashCode() {
			return System.identityHashCode(type) * 31 + ref.hashCode();
		}
	}

	/**
	 * True when the defaults of list mean the same through every reference that has
	 * them: none is written under an if constraint, none names its attribute with an
	 * index, and each value is a literal.
	 *
	 * Two references to one object whose action-level defaults are the same constraints,
	 * and such ones, have the same defaults in every use: each constraint names its
	 * attribute through the reference (PSSFlowDefaults.through), so it names the same
	 * attribute of the object through both; it applies without a condition, gives the
	 * same value, and is of the level of an action. So the selection of rule d) is the
	 * same for both references, and the defaults of one of them, applied once more,
	 * narrow and check nothing that they do not narrow and check once.
	 */
	private static boolean contextFree(List<PSSExpressionConstraint> list) {
		for (PSSExpressionConstraint c : list) {
			if (c.hasConditions() || c.attribute().getText().indexOf('[') >= 0)
				return false;
			if (!(c instanceof PSSDefaultDisableConstraint) && !(c.defaultValue() instanceof PSSPrimaryExpression))
				return false;
		}
		return true;
	}

	/** An object that equals only itself, for keys of constraint lists. */
	private static final class Identity {
		private final Object o;

		Identity(Object o) {
			this.o = o;
		}

		@Override
		public boolean equals(Object x) {
			return x instanceof Identity && ((Identity) x).o == o;
		}

		@Override
		public int hashCode() {
			return System.identityHashCode(o);
		}
	}

	/**
	 * Of the references to one flow object that take part in the scenario, those that
	 * groups() keys a group by: the solved action's own and those with action-level
	 * defaults added (a reference in m_same_as is keyed by the one it names).
	 */
	private static final class ObjectRefs {
		final List<PSSFlowRefInst> keys = new ArrayList<PSSFlowRefInst>();
		/** whether a reference has no action-level defaults in this solve */
		boolean plain;
	}

	/**
	 * The references to object as addReferenceDefaults found them; for an object it has
	 * not visited, whose other references add no defaults, found here.
	 */
	private ObjectRefs objectRefs(PSSStructInst object) {
		ObjectRefs o = m_object_refs.get(object);
		if (o != null)
			return o;
		o = new ObjectRefs();
		for (PSSFlowRefInst ref : object.getReferences()) {
			if (!inScenario(ref))
				continue;
			if (ref.getParent() == m_inst)
				o.keys.add(ref);
			else
				o.plain = true;
		}
		m_object_refs.put(object, o);
		return o;
	}

	/** True when ref belongs to the solved action or to an action that takes part in the scenario. */
	private boolean inScenario(PSSFlowRefInst ref) {
		PSSInst action = ref.getParent();
		return action == m_inst || (action instanceof PSSActionInst && ((PSSActionInst) action).isInScenario());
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
	 * Section 13.1.11 b), d) and e)): of the constraints on one attribute, the one of
	 * the highest context level, and within a level the last one, decides (see
	 * PSSDefault.inEffect). Rule h): the defaults on the attributes of a flow object are
	 * selected for each reference to it separately, and every default in effect through
	 * one of them holds (see groups()).
	 *
	 * The selection is made anew for each use, because a constraint counts only while
	 * the conditions of the if constraints around it hold.
	 *
	 * A condition or an attribute that names an element past the end of a rand list
	 * (PSSException.failedDraw) leaves it open whether the default applies, and to what.
	 * The values drawn cannot satisfy it then: with failDraw the exception is passed on
	 * and the draw fails; without, the default is left out and narrows no domain.
	 */
	private List<PSSDefault> effectiveDefaults(boolean failDraw) {
		if (m_defaults.isEmpty())
			return m_defaults;
		List<PSSDefault> active = new ArrayList<PSSDefault>();
		IdentityHashMap<PSSDefault, PSSInst> targets = new IdentityHashMap<PSSDefault, PSSInst>();
		for (PSSDefault d : m_defaults) {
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
			List<PSSInst> scalars = d.isDisable() ? Collections.<PSSInst>emptyList() : PSSDefault.scalarsOf(target);
			if (scalars.isEmpty()) {
				// Rule e) gives an aggregate that comprises no rand scalar attribute no default.
				// One without an element stays under the whole constraint, which a value of
				// another size does not meet.
				List<PSSInst> parts = d.isDisable() ? null : PSSDefault.partsOf(target);
				if (parts != null && !parts.isEmpty())
					continue;
				active.add(d);
				targets.put(d, target);
			}
			// Rule e): a default value constraint on an aggregate is one on each rand scalar
			// attribute it comprises, in the place of the whole one.
			for (PSSInst scalar : scalars) {
				PSSDefault part = m_default_parts.computeIfAbsent(d, k -> new IdentityHashMap<PSSInst, PSSDefault>())
					.computeIfAbsent(scalar, k -> d.part(k));
				active.add(part);
				targets.put(part, scalar);
			}
		}

		Set<PSSDefault> in_effect = Collections.newSetFromMap(new IdentityHashMap<PSSDefault, Boolean>());
		for (List<PSSDefault> group : groups(active).lists.values())
			in_effect.addAll(PSSDefault.inEffect(group, targets));
		active.removeIf(d -> !in_effect.contains(d));
		return active;
	}

	/**
	 * The defaults of active, grouped for the selection of rule d) (see groups()), and
	 * the group that applies through each reference.
	 */
	private final class Groups {
		/**
		 * The key null holds the defaults on the attributes of the solved action and of
		 * its struct fields. A reference keys the defaults on the attributes of its flow
		 * object that apply through it: those of the object's type and of the struct types
		 * in it, and those of its action that name the attribute through it. A flow object
		 * keys the defaults of its type alone, which apply through each of its references
		 * whose action adds none.
		 */
		final LinkedHashMap<Object, List<PSSDefault>> lists = new LinkedHashMap<Object, List<PSSDefault>>();
		/** the flow objects with a default in active, in the order of their first one */
		final List<PSSStructInst> objects = new ArrayList<PSSStructInst>();

		/** The key of the group that applies through ref, a reference to an object of objects. */
		Object keyOf(PSSFlowRefInst ref) {
			if (lists.containsKey(ref))
				return ref;
			PSSFlowRefInst same = m_same_as.get(ref);
			return same != null ? same : ref.getVar();
		}
	}

	/**
	 * The defaults of active, grouped for the selection of rule d). Rule h) selects the
	 * defaults on the attributes of a flow object for each reference to it that takes
	 * part in the scenario, the solved action's included, from those that apply through
	 * it. The references whose groups hold the same defaults share one group: those whose
	 * actions add no default to the object share that of the object's type, and one in
	 * m_same_as shares that of the reference it names.
	 */
	private Groups groups(List<PSSDefault> active) {
		Groups res = new Groups();
		List<PSSDefault> own = new ArrayList<PSSDefault>();
		res.lists.put(null, own);
		IdentityHashMap<PSSStructInst, List<PSSDefault>> of_type = new IdentityHashMap<PSSStructInst, List<PSSDefault>>();
		IdentityHashMap<PSSFlowRefInst, List<PSSDefault>> of_action = new IdentityHashMap<PSSFlowRefInst, List<PSSDefault>>();
		for (PSSDefault d : active) {
			PSSFlowRefInst ref = d.via != null ? d.via
				: d.ctx == m_inst ? PSSFlowDefaults.through(m_inst, d.constraint) : null;
			if (ref != null && ref.getVar() instanceof PSSStructInst) {
				of_action.computeIfAbsent(ref, k -> new ArrayList<PSSDefault>()).add(d);
				addObject(res.objects, (PSSStructInst) ref.getVar());
			} else if (d.flow_object != null) {
				of_type.computeIfAbsent(d.flow_object, k -> new ArrayList<PSSDefault>()).add(d);
				addObject(res.objects, d.flow_object);
			} else {
				own.add(d);
			}
		}
		for (PSSStructInst object : res.objects) {
			List<PSSDefault> type = of_type.getOrDefault(object, Collections.<PSSDefault>emptyList());
			ObjectRefs refs = objectRefs(object);
			for (PSSFlowRefInst ref : refs.keys) {
				List<PSSDefault> group = new ArrayList<PSSDefault>(type);
				group.addAll(of_action.getOrDefault(ref, Collections.<PSSDefault>emptyList()));
				res.lists.put(ref, group);
			}
			if (refs.plain)
				res.lists.put(object, type);
		}
		return res;
	}

	/** The number of groups that groups() makes of the active defaults (for the unit tests). */
	int groupCount() {
		List<PSSDefault> active = new ArrayList<PSSDefault>();
		for (PSSDefault d : m_defaults) {
			if (d.constraint.isActive(d.ctx))
				active.add(d);
		}
		return groups(active).lists.size();
	}

	/**
	 * For withFlowDefaults: a default of the reference that m_same_as names for member,
	 * as it applies through member, which a message lists as a default of its own.
	 */
	private static final class SharedDefault {
		final PSSDefault d;
		final PSSFlowRefInst member;

		SharedDefault(PSSDefault d, PSSFlowRefInst member) {
			this.d = d;
			this.member = member;
		}

		@Override
		public boolean equals(Object o) {
			return o instanceof SharedDefault && ((SharedDefault) o).d == d && ((SharedDefault) o).member == member;
		}

		@Override
		public int hashCode() {
			return System.identityHashCode(d) * 31 + System.identityHashCode(member);
		}
	}

	private static PSSDefault defaultOf(Object item) {
		return item instanceof SharedDefault ? ((SharedDefault) item).d : (PSSDefault) item;
	}

	private static void addObject(List<PSSStructInst> objects, PSSStructInst object) {
		for (PSSStructInst o : objects) {
			if (o == object)
				return;
		}
		objects.add(object);
	}

	/**
	 * Names, after the failure of a solve, the default value constraints in effect on
	 * the attributes of flow objects, each with the references it applies through (PSS
	 * 3.1 Section 13.1.11 h)): such a default may be declared in another action than the
	 * one solved. With none in effect, e is returned as it is.
	 *
	 * @param e the failure of the solve
	 * @return the failure to report
	 */
	public PSSException withFlowDefaults(PSSException e) {
		if (m_defaults.isEmpty())
			return e;
		// each default value constraint in effect through a reference, with those references;
		// a default that applies through a reference in m_same_as is listed as the
		// SharedDefault of that reference
		LinkedHashMap<Object, List<PSSFlowRefInst>> through = new LinkedHashMap<Object, List<PSSFlowRefInst>>();
		IdentityHashMap<PSSDefault, PSSInst> targets = new IdentityHashMap<PSSDefault, PSSInst>();
		try {
			List<PSSDefault> active = new ArrayList<PSSDefault>();
			for (PSSDefault d : m_defaults) {
				if (d.constraint.isActive(d.ctx)) {
					targets.put(d, d.target());
					active.add(d);
				}
			}
			Groups groups = groups(active);
			// per group, its default value constraints in effect, in the order of active
			HashMap<Object, List<PSSDefault>> in_effect = new HashMap<Object, List<PSSDefault>>();
			for (PSSStructInst object : groups.objects) {
				for (PSSFlowRefInst ref : object.getReferences()) {
					if (!inScenario(ref))
						continue;
					List<PSSDefault> effect = in_effect.computeIfAbsent(groups.keyOf(ref), key -> {
						Set<PSSDefault> set = PSSDefault.inEffect(groups.lists.get(key), targets);
						List<PSSDefault> list = new ArrayList<PSSDefault>();
						for (PSSDefault d : active) {
							if (!d.isDisable() && set.contains(d))
								list.add(d);
						}
						return list;
					});
					PSSFlowRefInst same = m_same_as.get(ref);
					for (PSSDefault d : effect) {
						Object item = same != null && d.via == same ? new SharedDefault(d, ref) : d;
						through.computeIfAbsent(item, k -> new ArrayList<PSSFlowRefInst>()).add(ref);
					}
				}
			}
		} catch (RuntimeException ex) {
			// a default whose condition or attribute cannot be evaluated: the failure is
			// reported without the list
			return e;
		}
		if (through.isEmpty())
			return e;
		// the defaults on the variable whose domain became empty, when there are any
		List<Object> named = new ArrayList<Object>();
		for (Object item : through.keySet()) {
			if (e.getSubject() != null && targets.get(defaultOf(item)) == e.getSubject())
				named.add(item);
		}
		List<String> items = new ArrayList<String>();
		for (Object item : named.isEmpty() ? through.keySet() : named) {
			// the traversals of one action handle have references of one name
			Set<String> refs = new LinkedHashSet<String>();
			for (PSSFlowRefInst r : through.get(item))
				refs.add("'" + r.getHierarchyId() + "'");
			items.add(defaultOf(item).constraint.defaultText() + " through " + String.join(", ", refs));
		}
		return e.withDetail(named.isEmpty()
			? "; the default constraints on flow object attributes in this solve: " + String.join(", ", items)
			: "; the default constraints on it: " + String.join(", ", items));
	}

	void reduceDefaultDomain () {
		for (PSSDefault d : effectiveDefaults(false)) {
			// Get random variable from syntax: (default hierarchical_id '==' constant_expression ';')
			PSSInst def_inst = d.target();
			if (inFixed(def_inst))
				continue;

			// Assign domain of the random variable as default constraint
			PSSDomainMap def_map;
			try {
				def_map = d.constraint.deduceDomain(d.ctx);
			} catch (RuntimeException e) {
				failedDraw(e);
				continue;
			}
			PSSDomain def_domain = def_map.getMap().get(def_inst);
			if (def_domain == null)
				continue;	// an aggregate with no value for the attribute; validate() rejects every draw
			saveDomain(def_inst);
			assign(def_inst, def_domain);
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
		for (PSSDefault d : effectiveDefaults(false))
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
					result.joinIn(d_map);
				}
			}

		}

		LinkedHashMap<PSSInst, PSSDomain> map = result.getMap();
		for (PSSInst var : map.keySet()) {
			if (inFixed(var))
				continue;
			PSSDomain domain = map.get(var);
			saveDomain(var);
			assign(var, domain);
			m_inst.run().log().Info(var.getId() + " domain: " + domain.getText());
		}
	}

	public boolean validate () {
		m_unmet_default = null;
		m_unmet = null;
		m_unmet_whole = null;
		m_unmet_item = null;
		// Validate default constraint (PSS 3.1 Section 13.1.11 a): "The equality shall hold")
		List<PSSDefault> defaults;
		try {
			defaults = effectiveDefaults(true);
		} catch (RuntimeException e) {
			failedDraw(e);
			return false;
		}
		for (PSSDefault d : defaults) {
			if (holds(d.constraint, d.ctx) == false) {
				unmet(d);
				return false;
			}
		}

		// Validate constraint
		for (PSSInst item : m_inst_list.keySet()) {
			PSSConstraintList c_list = m_inst_list.get(item);
			for (int i = 0; i < c_list.size(); i++) {
				if (holds(c_list.get(i), item) == false) {
					unmet(c_list.get(i), item);
					return false;
				}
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

	/**
	 * Records, when a solve runs out of draws, what the last draw checked does not
	 * satisfy (see noValues). The check of each draw notes it, so that naming it
	 * evaluates no constraint again. Nothing is recorded when no check noted one.
	 */
	private void recordRejection() {
		if (m_unmet_default != null) {
			PSSExpressionConstraint c = m_unmet_default.constraint;
			m_rejection_where = c.where();
			m_rejection = c instanceof PSSDefaultDisableConstraint ? c.getText()
				: "default " + c.attribute().getText() + " == " + c.defaultValue().getText();
		} else if (m_unmet != null) {
			m_rejection_where = m_unmet.where();
			m_rejection = m_unmet.getText();
			m_rejection_held = heldField(m_unmet_whole, m_unmet_item);
			if (m_rejection_held == null && m_inst instanceof PSSActionInst) {
				m_rejection_held = PSSHandleComp.heldRandom(m_unmet_whole, m_unmet_item, (PSSActionInst) m_inst);
				if (m_rejection_held != null)
					m_rejection_member = m_unmet_whole;
			}
		}
	}

	/** Notes d as what the check of a draw finds not to hold, when it is the first of that check. */
	private void unmet(PSSDefault d) {
		if (m_unmet_default == null && m_unmet == null)
			m_unmet_default = d;
	}

	/**
	 * Notes c, after its validate() on item, as what the check of a draw finds not to
	 * hold, when it is the first of that check.
	 */
	private void unmet(PSSConstraint c, PSSInst item) {
		if (m_unmet_default == null && m_unmet == null) {
			m_unmet = c.rejecting();
			m_unmet_whole = c;
			m_unmet_item = item;
		}
	}

	/**
	 * A random field of an action that contains the solved one, which c, an expression
	 * constraint of the with block of the traversal of the solved action evaluated on
	 * item, reads; null when c is no such constraint or reads no such field. That field
	 * is drawn in the solve of its own action, before this traversal, and keeps its
	 * value in this solve, so no draw of this solve can satisfy c when that value does
	 * not (PSS 3.1 Section 13.4.9 would have the solve of its action take c into
	 * account).
	 */
	private PSSInst heldField(PSSConstraint c, PSSInst item) {
		if (item != m_inst || !(m_inst instanceof PSSActionInst) || !(c instanceof PSSExpressionConstraint))
			return null;
		PSSConstraintList inline = ((PSSActionInst) m_inst).getConstraintList();
		boolean in_with = false;
		for (int i = 0; i < inline.size() && !in_with; i++)
			in_with = inline.get(i) == c;
		if (!in_with)
			return null;
		List<PSSInst> insts;
		try {
			insts = ((PSSExpressionConstraint) c).getExpression().getInsts(item);
		} catch (RuntimeException e) {
			return null;
		}
		for (PSSInst v : insts) {
			if (!(v instanceof PSSIScalarInst) || !v.isRandomable() || isDrawn(v))
				continue;
			PSSInst owner = v.getContainer();
			while (owner != null && !(owner instanceof PSSActionInst))
				owner = owner.getContainer();
			for (PSSInst p = m_inst.getContainer(); owner != null && p != null; p = p.getContainer()) {
				if (p == owner)
					return v;
			}
		}
		return null;
	}

	/**
	 * The failure to report when the solve of action ends in failure: a solve that ran
	 * out of draws (PSSRandom.limitRetry) is reported as a RANDOMIZE error that names
	 * the action and, when known, the constraint that the last draw checked in the
	 * attempt reported does not satisfy, with its location. When that constraint is one
	 * of the with block of the traversal and reads a random field of a containing action
	 * (see heldField), or one of the holder of the handle that action is a traversal of
	 * on the comp of that handle that reads a random field of the holder (see
	 * PSSHandleComp.heldRandom), the solve is reported as [UNSUPPORTED] instead. Any other failure
	 * is returned as it is.
	 *
	 * @param failure the failure of the solve
	 * @param action  the action solved
	 * @return the failure to report
	 */
	public PSSException noValues(PSSException failure, PSSInst action) {
		if (failure.getID() != null || !RANDOMIZE_FAIL.equals(failure.getMessage()))
			return failure;
		if (m_rejection_member != null && action instanceof PSSActionInst)
			return PSSHandleComp.heldRandomError(m_rejection_member, m_rejection_held, (PSSActionInst) action);
		if (m_rejection_held != null)
			return (PSSException) PSSException.error("UNSUPPORTED", (m_rejection_where == null ? "" : m_rejection_where)
				+ PSSMessage.unsupported("in-line constraint of the traversal of '" + action.getMessageId()
					+ "' on the random field '" + m_rejection_held.getMessageId() + "' of a containing action, which is"
					+ " solved before the traversal (PSS 3.1 Sections 13.1.4, 13.4.9)", m_rejection),
				System.currentTimeMillis());
		String text = RANDOMIZE_FAIL + " in the solve of '" + action.getMessageId() + "'";
		if (m_rejection != null)
			text = (m_rejection_where == null ? "" : m_rejection_where) + text + ": the values of the last draw do not"
				+ " satisfy '" + m_rejection + "'";
		return (PSSException) PSSException.error(RANDOMIZE, text, System.currentTimeMillis());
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
		m_rejection = null;
		m_rejection_where = null;
		m_rejection_held = null;
		m_rejection_member = null;
		m_unmet_default = null;
		m_unmet = null;
		m_unmet_whole = null;
		m_unmet_item = null;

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
			try {
				m_inst.run().random().limitRetry(++retry);
			} catch (PSSException e) {
				recordRejection();
				throw e;
			}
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
	 * -solver retry, up to three attempts, each from the domains the fields had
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
			// the failure reported is that of this attempt, so is the constraint named with it
			final String rejection = m_rejection;
			final String rejection_where = m_rejection_where;
			final PSSInst rejection_held = m_rejection_held;
			final PSSConstraint rejection_member = m_rejection_member;
			restoreSavedDomains();
			m_inst.run().log().Info("retry solver: " + e.getMessage() + "; solving again with -solver propagate");
			LinkedHashMap<PSSInst, PSSIntDomain> base = new LinkedHashMap<PSSInst, PSSIntDomain>();
			PSSPropagator prop;
			try {
				prop = narrowBeforeDraws(base);
			} catch (PSSException proven) {
				// No draw is involved: no values satisfy the constraints.
				if (!givesUp(proven))
					throw proven;
				m_rejection = rejection;
				m_rejection_where = rejection_where;
				m_rejection_held = rejection_held;
				m_rejection_member = rejection_member;
				throw raisedNow(e);
			}
			try {
				return drawPropagated(prop, base);
			} catch (PSSException e2) {
				if (!givesUp(e2))
					throw e2;
				m_rejection = rejection;
				m_rejection_where = rejection_where;
				m_rejection_held = rejection_held;
				m_rejection_member = rejection_member;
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
	 * The default solver: each assignment of the int, bit and bool fields that the
	 * constraints read, and that satisfies them, has the same probability, given the
	 * values of the fields this solve does not draw. PSSPropagator narrows the fields to
	 * a box that holds every solution; each draw then takes every field of the box by
	 * value (PSSIntDomain.evenly), except that an equality with a field of coefficient 1
	 * or -1 computes that field from the others; a draw that is no solution is rejected
	 * as a whole and drawn again. Every solution is the image of one draw of the fields
	 * not computed, so each is accepted with the same probability.
	 *
	 * A solve whose constraints this does not hold for (see outsideUniform), or with no
	 * solution in UNIFORM_DRAWS draws, is solved by solveRetryThenPropagate() from the
	 * state before this one, the random sequence included, with an Info line that names
	 * the reason: the output is then that of -solver retry, after the Debug lines of the
	 * draws of this one.
	 *
	 * @return the number of draws of the attempt that succeeded
	 */
	public int solveUniform() {
		PSSRandom random = m_inst.run().random();
		long entry = random.state();
		String reason;
		try {
			reason = outsideUniform();
			if (reason == null) {
				int draws = drawUniform();
				if (draws > 0)
					return draws;
				reason = "no draw met the constraints in " + uniformDraws() + " draws";
			}
		} catch (PSSException e) {
			// The fallback meets the same error, or none, at the point -solver retry does.
			reason = e.getMessage();
		}
		restoreSavedDomains();
		random.restore(entry);
		m_failed_draws = 0;
		m_failed_draw = null;
		m_inst.run().log().Info("uniform solver: " + reason + "; solving with -solver retry");
		return solveRetryThenPropagate();
	}

	/** at most this many draws of solveUniform(), and at most the retry limit */
	static final int UNIFORM_DRAWS = 500;

	/**
	 * The number of draws in a row of -solver propagate that draw again only the
	 * variables of the constraints that do not hold, after which one draw also draws again
	 * the variables linked to them (see linkedVariables).
	 */
	static final int REDRAW_WIDEN = 64;

	/**
	 * As REDRAW_WIDEN, for draws in a row that each draw again the same variables: the
	 * values kept likely leave them no solution, while draws that solve some of the
	 * constraints change the variables drawn again.
	 */
	static final int REDRAW_WIDEN_SAME = 16;

	/** Sends every solve of solveUniform() to the fallback; for tests only. */
	static boolean s_uniform_off = false;

	/**
	 * The drawn int, bit and bool fields that the constraints read, in the order the
	 * constraints read them, and the scalars they read that this solve does not draw;
	 * filled by outsideUniform().
	 */
	private final LinkedHashSet<PSSInst> m_uniform_reads = new LinkedHashSet<PSSInst>();
	private final LinkedHashSet<PSSInst> m_uniform_constants = new LinkedHashSet<PSSInst>();

	private int uniformDraws() {
		return Math.min(UNIFORM_DRAWS, m_inst.run().random().retryLimit());
	}

	/**
	 * Null when solveUniform() can draw this solve, else the reason it cannot: no default
	 * constraint (whether one applies depends on the values drawn) and no rand list (its
	 * elements depend on its size), and every constraint a comparison or a 'unique' whose
	 * paths name the same instances whatever is drawn, and that reads, of the fields this
	 * solve draws, int, bit and bool fields only, not by their bits. A constraint that reads
	 * no such field holds. Fills m_uniform_reads and m_uniform_constants; draws nothing.
	 */
	private String outsideUniform() {
		m_uniform_reads.clear();
		m_uniform_constants.clear();
		if (s_uniform_off)
			return "the uniform solver is off";
		if (!m_defaults.isEmpty())
			return "a default constraint applies";
		if (!m_randomized_lists.isEmpty())
			return "'" + m_randomized_lists.iterator().next().getMessageId() + "' is a rand list";
		for (Map.Entry<PSSInst, PSSConstraintList> e : m_inst_list.entrySet()) {
			PSSInst scope = e.getKey();
			PSSConstraintList list = e.getValue();
			for (int i = 0; i < list.size(); i++) {
				PSSConstraint c = list.get(i);
				String reason;
				if (c instanceof PSSUniqueConstraint)
					reason = uniqueOutside((PSSUniqueConstraint) c, scope);
				else if (c.getClass() == PSSExpressionConstraint.class)
					reason = expressionOutside((PSSExpressionConstraint) c, scope);
				else
					reason = "'" + c.getText() + "' is no comparison and no unique constraint";
				if (reason != null)
					return reason;
			}
		}
		return null;
	}

	/** outsideUniform() for the expression constraint c evaluated in scope. */
	private String expressionOutside(PSSExpressionConstraint c, PSSInst scope) {
		List<PSSExpression> paths = PSSPathReads.paths(c.getExpression());
		if (paths == null)
			return "'" + c.getText() + "' reads through a call or an operator that the uniform solver does not read";
		Set<PSSExpression> bits = Collections.newSetFromMap(new IdentityHashMap<PSSExpression, Boolean>());
		bits.addAll(PSSPathReads.bitPaths(c.getExpression()));
		boolean reads_drawn = false;
		for (PSSExpression p : paths) {
			if (!PSSPathReads.fixedIndexes(p, scope, this::isDrawnScalar))
				return "'" + p.getText() + "' has an index that reads a random field";
			List<PSSInst> insts = PSSPathReads.resolve(p, scope);
			if (insts == null)
				return "'" + c.getText() + "' reads a map, a set or a static constant";
			for (PSSInst inst : insts) {
				boolean by_bits = bits.contains(p);
				if (inst instanceof PSSIntInst && ((PSSIntInst) inst).takeBitSelect() >= 0)
					by_bits = true;
				for (PSSInst s : scalars(inst)) {
					String reason = readOutside(s);
					if (reason != null)
						return reason;
					if (!isDrawn(s))
						continue;
					if (by_bits)
						return "'" + c.getText() + "' reads the bits of the random field '" + s.getMessageId() + "'";
					reads_drawn = true;
				}
			}
		}
		if (!reads_drawn && !holds(c, scope))
			return "'" + c.getText() + "' does not hold";
		// A constraint that -solver retry cannot narrow by (one that is no logical
		// expression, say) ends the solve there: the fallback reports it the same way. A
		// PSS-ERROR here may come from the values before the draws, as a division by a
		// field not yet drawn, so it is left to the check of the draws, which meets an
		// error that does not depend on them as well and falls back.
		try {
			c.deduceDomain(scope);
		} catch (PSSException e) {
			if (e.getID() == null && !PSSException.isFailedDraw(e))
				throw e;
		}
		return null;
	}

	/** outsideUniform() for the 'unique' u evaluated in scope. */
	private String uniqueOutside(PSSUniqueConstraint u, PSSInst scope) {
		List<PSSInst> operands = u.operands(scope, this::isDrawnScalar);
		if (operands == null)
			return "'" + u.getText() + "' has an operand that the uniform solver does not read";
		for (PSSInst inst : operands) {
			for (PSSInst s : scalars(inst)) {
				String reason = readOutside(s);
				if (reason != null)
					return reason;
			}
		}
		return null;
	}

	/**
	 * Notes s, a scalar that a constraint reads, in m_uniform_reads or m_uniform_constants;
	 * the reason the uniform solver cannot draw it when it is drawn and no int, bit or bool
	 * field, or a field of a flow object read unchanged.
	 */
	private String readOutside(PSSInst s) {
		if (!isDrawn(s)) {
			if (s instanceof PSSIScalarInst)
				m_uniform_constants.add(s);
			return null;
		}
		if (!isDrawnScalar(s) || s instanceof PSSEnumInst)
			return "'" + s.getMessageId() + "' is a random " + (s instanceof PSSEnumInst ? "enum" : s.getType())
				+ " field";
		if (inFixed(s))
			return "'" + s.getMessageId() + "' is read unchanged";
		m_uniform_reads.add(s);
		return null;
	}

	/** The scalars of an aggregate, or inst itself. */
	private static List<PSSInst> scalars(PSSInst inst) {
		List<PSSInst> parts = PSSDefault.scalarsOf(inst);
		return parts.isEmpty() && !(inst instanceof PSSIAggregate) ? List.of(inst) : parts;
	}

	/**
	 * The draws of solveUniform(), for a solve that outsideUniform() takes: the number of
	 * draws when one is a solution, or 0 when none of uniformDraws() draws is, or when a
	 * draw changes a field the constraints read that is no variable, or fails
	 * (PSSException.failedDraw).
	 */
	private int drawUniform() {
		LinkedHashMap<PSSInst, PSSIntDomain> base = new LinkedHashMap<PSSInst, PSSIntDomain>();
		PSSPropagator prop = narrowUnlogged(base);
		for (PSSInst v : m_uniform_reads)
			base.putIfAbsent(v, (PSSIntDomain) v.getInitDomain());
		for (Map.Entry<PSSInst, PSSIntDomain> b : base.entrySet()) {
			saveDomain(b.getKey());
			assign(b.getKey(), b.getValue().evenly());
		}
		LinkedHashMap<PSSInst, PSSLinear> computed = computedFields(prop.equalities(), base);
		List<String> constants = constantValues();
		int failed_draws = m_failed_draws;
		int limit = uniformDraws();
		for (int draws = 1; draws <= limit; draws++) {
			m_inst.randomize();
			if (!constants.equals(constantValues()))
				return 0;
			boolean solution = compute(computed, base) && validate();
			if (m_failed_draws != failed_draws)
				return 0;
			if (solution) {
				for (Map.Entry<PSSInst, PSSIntDomain> b : base.entrySet())
					assign(b.getKey(), b.getValue());
				// A later solve that randomizes a flow object of this one again draws its
				// attributes from the domains this solve leaves them, as after -solver retry:
				// those that the constraints give each field for the values of the others.
				reduceDomain();
				return draws;
			}
		}
		return 0;
	}

	/**
	 * The fields that the equalities compute, each with its equality, in the order to
	 * compute them: for each equality in turn, of its fields with coefficient 1 or -1 in
	 * base that no equality taken before reads, the one with the most values. A field
	 * computed reads only fields drawn and fields computed before it.
	 */
	private static LinkedHashMap<PSSInst, PSSLinear> computedFields(List<PSSLinear> equalities,
			Map<PSSInst, PSSIntDomain> base) {
		LinkedHashMap<PSSInst, PSSLinear> res = new LinkedHashMap<PSSInst, PSSLinear>();
		Set<PSSInst> read = Collections.newSetFromMap(new IdentityHashMap<PSSInst, Boolean>());
		for (PSSLinear e : equalities) {
			PSSInst best = null;
			BigInteger most = null;
			for (Map.Entry<PSSInst, BigInteger> t : e.terms().entrySet()) {
				PSSInst v = t.getKey();
				if (t.getValue().abs().equals(BigInteger.ONE) && !read.contains(v) && base.containsKey(v)) {
					BigInteger count = base.get(v).count();
					if (most == null || count.compareTo(most) > 0) {
						best = v;
						most = count;
					}
				}
			}
			if (best != null) {
				res.put(best, e);
				read.addAll(e.terms().keySet());
			}
		}
		return res;
	}

	/**
	 * Gives each field of computed the value its equality 'e == 0' leaves it with the
	 * values drawn; false when that value is not in its domain of base.
	 */
	private static boolean compute(LinkedHashMap<PSSInst, PSSLinear> computed, Map<PSSInst, PSSIntDomain> base) {
		for (Map.Entry<PSSInst, PSSLinear> c : computed.entrySet()) {
			PSSInst v = c.getKey();
			BigInteger rest = c.getValue().constant();
			BigInteger coefficient = null;
			for (Map.Entry<PSSInst, BigInteger> t : c.getValue().terms().entrySet()) {
				if (t.getKey() == v)
					coefficient = t.getValue();
				else
					rest = rest.add(t.getValue().multiply(t.getKey().toVal().toBigInteger()));
			}
			// coefficient * v + rest == 0, with coefficient 1 or -1
			PSSIntVal value = new PSSIntVal(rest.multiply(coefficient).negate());
			if (!base.get(v).InRange(value).toBool())
				return false;
			v.assign(value);
		}
		return true;
	}

	/** The values of m_uniform_constants. */
	private List<String> constantValues() {
		List<String> res = new ArrayList<String>(m_uniform_constants.size());
		for (PSSInst s : m_uniform_constants) {
			PSSVal v = s.toVal();
			res.add(v == null ? null : v.getText());
		}
		return res;
	}

	/**
	 * e to throw after later messages: a PSS-ERROR is stamped again, so that its time
	 * follows theirs.
	 */
	private static RuntimeException raisedNow(PSSException e) {
		if (e.getID() == null)
			return e;
		return ((PSSException) PSSException.error(e.getID(), e.getMessage(), System.currentTimeMillis()))
			.withSubject(e.getSubject());
	}

	/**
	 * Gives v the domain d. An empty domain raises the OVERCONSTRAINT error of v, which
	 * records v as its subject: the text names v by a path that the attributes of two
	 * flow objects share.
	 */
	private static void assign(PSSInst v, PSSDomain d) {
		try {
			v.assignDomain(d);
		} catch (PSSException e) {
			throw isEmptyDomain(e) ? e.withSubject(v) : e;
		}
	}

	/** True for the failures that end a solver without a fault in the model: no value found. */
	public static boolean givesUp(PSSException e) {
		return isEmptyDomain(e) || (e.getID() == null && RANDOMIZE_FAIL.equals(e.getMessage()))
			|| RANDOMIZE.equals(e.getID());
	}

	/** True for the failure that assignDomain() raises for an empty domain. */
	private static boolean isEmptyDomain(PSSException e) {
		return "OVERCONSTRAINT".equals(e.getID());
	}

	/**
	 * Solves with -solver propagate: narrows the domains of the variables of linear
	 * comparisons and of 'unique' (PSSPropagator) before the first draw, draws them one
	 * by one from what the values drawn so far leave, and after a failed check re-draws
	 * only the variables of the violated constraints.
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
		PSSPropagator prop = narrowUnlogged(base);
		logDomains(base);
		return prop;
	}

	/** narrowBeforeDraws() without the log of the domains. */
	private PSSPropagator narrowUnlogged(LinkedHashMap<PSSInst, PSSIntDomain> base) {
		// Default value constraints, as solve() applies them; PSSPropagator then
		// narrows every variable by its hard and default comparisons together.
		reduceDefaultDomain();

		PSSPropagator prop = new PSSPropagator(withDefaults(), this::isDrawnScalar);
		for (PSSInst v : prop.variables()) {
			base.put(v, (PSSIntDomain) v.getInitDomain());
		}
		if (!prop.narrow(base)) {
			// saved, so that a solver that draws after this error draws from the domain before it
			saveDomain(prop.emptyVariable());
			assign(prop.emptyVariable(), new PSSIntDomain());	// reports OVERCONSTRAINT
		}
		for (PSSInst v : prop.variables()) {
			saveDomain(v);
			assign(v, base.get(v));
		}
		return prop;
	}

	/** Logs the domain of each variable of base, as reduceDomain() does. */
	private void logDomains(Map<PSSInst, PSSIntDomain> base) {
		for (Map.Entry<PSSInst, PSSIntDomain> d : base.entrySet())
			m_inst.run().log().Info(d.getKey().getId() + " domain: " + d.getValue().getText());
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
		int partial = 0;	// the draws in a row of some variables only
		int same = 0;	// of those, the draws in a row of the variables of the last one
		Set<PSSInst> last = null;	// the variables the last of them drew again
		Set<PSSInst> redraw = null;	// null: everything
		m_rejection = null;
		m_rejection_where = null;
		m_rejection_held = null;
		m_rejection_member = null;
		m_unmet_default = null;
		m_unmet = null;
		m_unmet_whole = null;
		m_unmet_item = null;
		do {
			try {
				run.random().limitRetry(++retry);
			} catch (PSSException e) {
				if (!in_range && past_end != null)
					throw raisedNow(past_end);
				if (empty != null)
					throw raisedNow(empty);
				recordRejection();
				throw e;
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
			// The values kept may leave the variables drawn again no solution, so after
			// REDRAW_WIDEN such draws in a row, or REDRAW_WIDEN_SAME of the same variables,
			// a draw also draws the variables linked to them again.
			if (redraw == null || redraw.isEmpty()) {
				partial = 0;
				last = null;
			} else {
				same = redraw.equals(last) ? same + 1 : 1;
				last = redraw;
				if (++partial >= REDRAW_WIDEN || same >= REDRAW_WIDEN_SAME) {
					redraw = linkedVariables(redraw, base);
					partial = 0;
					last = null;
				}
			}
			if (redraw == null || !redraw.isEmpty()) {
				try {
					deduceOtherDomains(prop, base, others);
				} catch (PSSException e) {
					if (!isEmptyDomain(e))
						throw e;
					for (PSSInst v : prop.variables()) {
						if (prop.onlyInUnique(v))
							base.put(v, (PSSIntDomain) v.getInitDomain());
					}
					for (Map.Entry<PSSInst, PSSDomain> d : others.entrySet()) {
						// An array element that an earlier draw reached through a random
						// index was first narrowed from its domain of that draw.
						PSSDomain start = base.get(d.getKey());
						d.getKey().restoreDomain(start != null ? start : d.getValue());
					}
					empty = e;
					redraw = null;
					partial = 0;
					last = null;
				}
			}
			if (past_end_here == null)
				in_range = true;
			else
				past_end = past_end_here;
		} while (redraw == null || !redraw.isEmpty());

		for (PSSInst v : prop.variables()) {
			assign(v, base.get(v));
		}
		return retry;
	}

	/**
	 * Draws the variables of redraw (all when null): those of prop in their order, each
	 * from its base domain narrowed by the values of the variables before it and of the
	 * variables that keep their value, an operand of a 'unique' by value
	 * (PSSPropagator.inUnique); the others with randomize().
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
			PSSIntDomain d = open ? dom.get(v) : base.get(v);
			PSSIntDomain selected = m_selected.get(v);
			if (selected != null)
				d = d.withSelectsOf(selected);
			assign(v, prop.inUnique(v) ? d.evenly() : d);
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
	 * the domain that each of them had when it was first narrowed here. A variable that
	 * prop holds through 'unique' alone (PSSPropagator.onlyInUnique) gets that domain in
	 * base: the next draw starts it from there.
	 */
	private void deduceOtherDomains(PSSPropagator prop, Map<PSSInst, PSSIntDomain> base,
			Map<PSSInst, PSSDomain> before) {
		List<PSSInst> propagated = prop.variables();
		PSSDomainMap result = new PSSDomainMap();
		LinkedHashMap<PSSInst, PSSConstraintList> constraints = withDefaults();
		for (PSSInst inst : constraints.keySet()) {
			PSSConstraintList c_list = constraints.get(inst);
			for (int i = 0; i < c_list.size(); i++) {
				PSSDomainMap d_map = deduce(c_list.get(i), inst);
				if (d_map != null) {
					result.joinIn(d_map);
				}
			}
		}
		m_selected.clear();
		for (Map.Entry<PSSInst, PSSDomain> e : result.getMap().entrySet()) {
			if (!propagated.contains(e.getKey()) && !inFixed(e.getKey())) {
				saveDomain(e.getKey());
				before.putIfAbsent(e.getKey(), e.getKey().getDomain());
				assign(e.getKey(), e.getValue());
			} else if (e.getValue() instanceof PSSIntDomain) {
				PSSIntDomain d = (PSSIntDomain) e.getValue();
				if (prop.onlyInUnique(e.getKey())) {
					if (d.isEmpty())
						assign(e.getKey(), d);	// OVERCONSTRAINT, for this draw
					base.put(e.getKey(), d.elements());
				}
				if (d.hasSelects())
					m_selected.put(e.getKey(), d);
			}
		}
	}

	/**
	 * The variables of the constraints that do not hold: empty when all hold, null
	 * when a violated constraint names no variable that can be drawn alone.
	 */
	private Set<PSSInst> violatedVariables() {
		m_unmet_default = null;
		m_unmet = null;
		m_unmet_whole = null;
		m_unmet_item = null;
		Set<PSSInst> res = new LinkedHashSet<PSSInst>();
		// A failedDraw: the paths of a constraint cannot be resolved with the values drawn,
		// so no variable of it is known to be wrong alone.
		List<PSSDefault> defaults;
		try {
			defaults = effectiveDefaults(true);
		} catch (RuntimeException e) {
			failedDraw(e);
			return null;
		}
		for (PSSDefault d : defaults) {
			if (holds(d.constraint, d.ctx))
				continue;
			unmet(d);
			// a field read unchanged is not drawn again
			PSSInst target = d.target();
			if (inFixed(target))
				return null;
			res.add(target);
		}
		for (PSSInst item : m_inst_list.keySet()) {
			PSSConstraintList c_list = m_inst_list.get(item);
			for (int i = 0; i < c_list.size(); i++) {
				PSSConstraint c = c_list.get(i);
				try {
					if (c.validate(item)) continue;
				} catch (RuntimeException e) {
					failedDraw(e);
					unmet(c, item);
					return null;
				}
				unmet(c, item);
				if (!(c instanceof PSSExpressionConstraint)) return pastEndAfter(item, i);
				boolean any = false;
				List<PSSInst> insts;
				try {
					// also the operands that the evaluation skipped, as in 'x < 2 && l[x] == 5'.
					// The check above resolved the operands that it evaluated, so a path that
					// does not resolve here is of a skipped one (PSS 3.1 Section 8.4.4): the
					// draw is rejected by the evaluated operands, not by such an element.
					insts = ((PSSExpressionConstraint) c).getExpression().getInsts(item);
				} catch (RuntimeException e) {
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
	 * seeds and the variables linked to them: those that a constraint of the solve, or a
	 * default that applies, reads together with a variable of the result, for the values
	 * drawn, until no constraint adds one. A variable whose base domain has one value
	 * links nothing, as no draw changes it, and neither does a field of a flow object
	 * read unchanged. Drawn again together, the variables linked keep no value of the last
	 * draw that leaves them no solution, and the variables that no constraint links to
	 * them keep theirs. null, for a draw of every variable, when the instances that a
	 * constraint reads cannot be listed.
	 *
	 * @param seeds the variables of the constraints that do not hold
	 * @param base  the domains of the variables of PSSPropagator
	 * @return the variables to draw again, or null
	 */
	private Set<PSSInst> linkedVariables(Set<PSSInst> seeds, Map<PSSInst, PSSIntDomain> base) {
		List<Set<PSSInst>> reads = new ArrayList<Set<PSSInst>>();
		PSSLog log = m_inst.run().log();
		boolean muted = log.muteWarnings(true);
		try {
			for (Map.Entry<PSSInst, PSSConstraintList> e : withDefaults().entrySet()) {
				PSSConstraintList c_list = e.getValue();
				for (int i = 0; i < c_list.size(); i++) {
					Set<PSSInst> read = constraintReads(c_list.get(i), e.getKey(), base);
					if (read == null)
						return null;
					reads.add(read);
				}
			}
		} finally {
			log.muteWarnings(muted);
		}
		Set<PSSInst> res = new LinkedHashSet<PSSInst>(seeds);
		for (boolean grew = true; grew; ) {
			grew = false;
			for (Set<PSSInst> read : reads) {
				if (!res.containsAll(read) && !Collections.disjoint(res, read))
					grew |= res.addAll(read);
			}
		}
		return res;
	}

	/**
	 * The variables that c, evaluated in item, reads that a draw may change (see
	 * linkedVariables), or null when they cannot be listed: those of the operands of an
	 * expression or a 'unique', also of the operands that an evaluation skips, and those
	 * that the check of any other constraint reads for the values drawn.
	 */
	private Set<PSSInst> constraintReads(PSSConstraint c, PSSInst item, Map<PSSInst, PSSIntDomain> base) {
		List<PSSInst> insts = new ArrayList<PSSInst>();
		try {
			if (c instanceof PSSExpressionConstraint) {
				insts.addAll(((PSSExpressionConstraint) c).getExpression().getInsts(item));
			} else if (c instanceof PSSUniqueConstraint) {
				List<PSSInst> operands = ((PSSUniqueConstraint) c).operands(item, this::isDrawnScalar);
				if (operands == null)
					return null;
				insts.addAll(operands);
			} else {
				List<PSSInst> seen = new ArrayList<PSSInst>();
				PSSPathReads.observe(() -> c.probe(item), seen::add);
				// a path reports each instance it reads through: an aggregate that a path
				// continues into is not read as a whole
				for (PSSInst inst : seen) {
					if (scalars(inst).contains(inst) || seen.stream().noneMatch(s -> s != inst && within(s, inst)))
						insts.add(inst);
				}
			}
		} catch (RuntimeException e) {
			return null;
		}
		Set<PSSInst> res = new LinkedHashSet<PSSInst>();
		for (PSSInst inst : insts) {
			if (inst == null)
				continue;
			// resolving a bit-select leaves its bit on the field for the next read
			if (inst instanceof PSSIntInst)
				((PSSIntInst) inst).takeBitSelect();
			for (PSSInst v : scalars(inst)) {
				PSSIntDomain d = base.get(v);
				if (isDrawn(v) && !inFixed(v) && (d == null || d.count().compareTo(BigInteger.ONE) > 0))
					res.add(v);
			}
		}
		return res;
	}

	/** True when inst is outer or an instance that outer holds, at any depth. */
	private static boolean within(PSSInst inst, PSSInst outer) {
		for (PSSInst p = inst; p != null; p = p.getParent()) {
			if (p == outer)
				return true;
		}
		return false;
	}

	/**
	 * null, for violatedVariables(): the i-th constraint of item rejects the draw and
	 * names no variable to draw alone. With rand lists in the solve, the rest of its
	 * body, for an if or a foreach constraint, and the constraints after it are
	 * evaluated as well (PSSConstraint.probe), so that an element past the end of a rand
	 * list in them fails this draw too (see drawPropagated). The draw is rejected
	 * already, so their warnings and any other exception of theirs are left to a draw
	 * that reaches them.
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
					j = i;
				}
				if (!after) continue;
				PSSConstraintList c_list = m_inst_list.get(inst);
				for (; j < c_list.size(); j++) {
					try {
						c_list.get(j).probe(inst);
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
	 * action is solved). A flow object that the solve randomizes through a reference of
	 * the solved action counts as that action: the action that holds the object is
	 * another one.
	 */
	private boolean isDrawn(PSSInst v) {
		if (!(v instanceof PSSIScalarInst) || !v.isRandomable())
			return false;
		for (PSSInst p = v.getContainer(); p != null; p = p.getContainer()) {
			if (p == m_inst || m_flow_objects.contains(p))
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

	/** True when v is an attribute of a flow object that the solved action reads unchanged. */
	private boolean inFixed(PSSInst v) {
		if (m_fixed.isEmpty())
			return false;
		return fixedObjectOf(v) != null;
	}

	/** The flow object of m_fixed that holds v, or null. */
	private PSSStructInst fixedObjectOf(PSSInst v) {
		for (PSSInst p = v; p != null; p = p.getContainer()) {
			if (p instanceof PSSStructInst && m_fixed.contains(p))
				return (PSSStructInst) p;
		}
		return null;
	}

	public final LinkedHashMap<PSSInst, PSSConstraintList> getInstList() {
		return m_inst_list;
	}
}

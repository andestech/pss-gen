package pssgen.solver;

import java.util.*;

import pssgen.expr.PSSMemberPathElemExpression;
import pssgen.inst.PSSActionInst;
import pssgen.inst.PSSArrayInst;
import pssgen.inst.PSSFlowRefInst;
import pssgen.inst.PSSIScalarInst;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSListInst;
import pssgen.inst.PSSScope;
import pssgen.inst.PSSStringInst;
import pssgen.inst.PSSStructInst;
import pssgen.model.PSSActionModel;
import pssgen.model.PSSModel;
import pssgen.util.PSSException;
import pssgen.util.PSSMessage;
import pssgen.value.PSSStringVal;
import pssgen.value.PSSVal;

/**
 * PSS 3.1 Section 13.1.11 h): the default and default disable constraints on the
 * attributes of a flow object are resolved by rules d) and e) for each input and output
 * reference separately, and those that apply through different references do not
 * override or remove each other. If the resulting defaults of two references contradict
 * each other, the two references cannot refer to the same object.
 *
 * The defaults of a reference r are those of the object's type and of the struct types
 * in it, and those of r's action (its type and the with block of its traversal) that
 * name an attribute through r; the action is the higher-level context. Nothing declared
 * for another reference changes them.
 */
public final class PSSFlowDefaults {

	private PSSFlowDefaults() {
	}

	/** The value a resolved default gives one attribute, or why it cannot be known before the solve. */
	static final class Value {
		final PSSDefault def;
		final PSSInst target;
		/** null when the value cannot be known */
		final PSSVal val;
		/** why the value cannot be known; null when it is known */
		final String why;

		Value(PSSDefault def, PSSInst target, PSSVal val, String why) {
			this.def = def;
			this.target = target;
			this.val = val;
			this.why = why;
		}
	}

	/** The default value constraints in effect through one reference, by attribute. */
	public static final class Resolved {
		/** the reference, as messages name it, quoted */
		String label;
		/** per attribute, named by its path from the object, the value of the default in effect */
		final LinkedHashMap<String, Value> values = new LinkedHashMap<String, Value>();
		/** the defaults whose attribute cannot be resolved before the solve */
		final List<Value> unknown = new ArrayList<Value>();

		Resolved(String name) {
			this.label = "'" + name + "'";
		}

		/** @return {@code true} if no default value constraint is or may be in effect */
		public boolean isEmpty() {
			return values.isEmpty() && unknown.isEmpty();
		}

		/**
		 * What compare reads of this set, the label aside: two sets with equal signatures
		 * give the same result, and the same text but for the labels, against any set.
		 */
		Signature signature() {
			List<Object> parts = new ArrayList<Object>();
			for (Map.Entry<String, Value> e : values.entrySet()) {
				parts.add(e.getKey());
				addParts(e.getValue(), parts);
			}
			parts.add(null);
			for (Value v : unknown)
				addParts(v, parts);
			return new Signature(parts);
		}

		private static void addParts(Value v, List<Object> parts) {
			// the constraint is compared by identity: its text and location name it in a message
			parts.add(new Same(v.def.constraint));
			parts.add(v.val == null ? null : v.val.getClass().getName() + ":" + v.val.getText());
			parts.add(v.why);
		}
	}

	/** An object that equals only itself. */
	private static final class Same {
		private final Object o;

		Same(Object o) {
			this.o = o;
		}

		@Override
		public boolean equals(Object x) {
			return x instanceof Same && ((Same) x).o == o;
		}

		@Override
		public int hashCode() {
			return System.identityHashCode(o);
		}
	}

	/** The signature of a Resolved (see Resolved.signature). */
	static final class Signature {
		private final List<Object> parts;

		Signature(List<Object> parts) {
			this.parts = parts;
		}

		@Override
		public boolean equals(Object x) {
			return x instanceof Signature && ((Signature) x).parts.equals(parts);
		}

		@Override
		public int hashCode() {
			return parts.hashCode();
		}
	}

	/**
	 * The references to one flow object that take part in the scenario and have been
	 * compared with each other (see checkReferences), in the order they were compared,
	 * each with the defaults in effect through it.
	 */
	public static final class Compared {
		/** each reference with its defaults, or null when none is in effect through it */
		private final LinkedHashMap<PSSFlowRefInst, Resolved> resolved = new LinkedHashMap<PSSFlowRefInst, Resolved>();
		/** the order in which each reference with defaults was added */
		private final IdentityHashMap<PSSFlowRefInst, Integer> order = new IdentityHashMap<PSSFlowRefInst, Integer>();
		/** the references with defaults, by the signature of their defaults, each list in order */
		private final LinkedHashMap<Signature, List<PSSFlowRefInst>> by_signature = new LinkedHashMap<Signature, List<PSSFlowRefInst>>();
		private int next = 0;
		/**
		 * the number of references at the head of the object's list that are all in the
		 * record: the list only grows at its end, and a reference leaves it through remove
		 */
		private int head = 0;

		boolean contains(PSSFlowRefInst ref) {
			return resolved.containsKey(ref);
		}

		void add(PSSFlowRefInst ref, Resolved res) {
			if (res.isEmpty()) {
				resolved.put(ref, null);
				return;
			}
			resolved.put(ref, res);
			order.put(ref, next++);
			by_signature.computeIfAbsent(res.signature(), k -> new ArrayList<PSSFlowRefInst>()).add(ref);
		}

		/**
		 * Removes ref, which no longer refers to the object.
		 *
		 * @param ref a reference
		 */
		public void remove(PSSFlowRefInst ref) {
			// a reference the record does not hold lies behind its head, which stays valid
			if (!resolved.containsKey(ref))
				return;
			head = 0;
			Resolved res = resolved.remove(ref);
			order.remove(ref);
			if (res == null)
				return;
			Signature s = res.signature();
			List<PSSFlowRefInst> refs = by_signature.get(s);
			refs.remove(ref);
			if (refs.isEmpty())
				by_signature.remove(s);
		}

		/**
		 * The reference added first whose defaults conflict with res: the references of
		 * one signature conflict alike, so the first of each is compared.
		 *
		 * @return the reference, or null when none conflicts
		 */
		PSSFlowRefInst firstConflict(Resolved res) {
			PSSFlowRefInst first = null;
			for (List<PSSFlowRefInst> refs : by_signature.values()) {
				PSSFlowRefInst r = refs.get(0);
				if ((first == null || order.get(r) < order.get(first)) && compare(resolved.get(r), res) != null)
					first = r;
			}
			return first;
		}

		Resolved get(PSSFlowRefInst ref) {
			return resolved.get(ref);
		}
	}

	/** Why two references cannot refer to one object, or why that cannot be decided. */
	public static final class Conflict {
		/** the attribute, named by its path from the object */
		public final String attribute;
		/** true when the two sets of defaults cannot be compared on the attribute */
		public final boolean undecided;
		private final String text;

		Conflict(String attribute, boolean undecided, String text) {
			this.attribute = attribute;
			this.undecided = undecided;
			this.text = text;
		}

		/**
		 * The statement of the conflict: "the default constraints of 'a' and 'b'
		 * contradict on 'x'", or, when they cannot be compared, why not.
		 *
		 * @return the text
		 */
		public String text() {
			return text;
		}
	}

	/**
	 * The defaults in effect through ref.
	 *
	 * @param ref  a reference bound to a flow object
	 * @param name the reference as messages name it
	 * @return the defaults
	 */
	public static Resolved of(PSSFlowRefInst ref, String name) {
		PSSStructInst object = (PSSStructInst) ref.getVar();
		List<PSSDefault> all = new ArrayList<PSSDefault>();
		addTypeDefaults(ref, object, all);
		if (ref.getParent() instanceof PSSActionInst)
			addActionDefaults((PSSActionInst) ref.getParent(), ref, object, Integer.MAX_VALUE, all);
		return resolve(all, object, name);
	}

	/**
	 * The defaults in effect through the reference refId of a new instance of type, an
	 * action type that is not traversed yet, when the reference refers to the object of
	 * like. The instance is made for the comparison only and is not kept.
	 *
	 * @param type  an action type
	 * @param refId the name of its reference
	 * @param like  a reference bound to a flow object of the type of refId
	 * @return the defaults
	 */
	public static Resolved of(PSSActionModel type, String refId, PSSFlowRefInst like) {
		PSSActionInst inst = type.declInst(true);
		inst.setRun(like.run());
		PSSFlowRefInst ref = (PSSFlowRefInst) inst.findInstance(refId, PSSScope.Context.FLOW_REF);
		ref.bind(like.getVar());
		try {
			return of(ref, type.getId());
		} finally {
			ref.bind(null);
		}
	}

	/**
	 * Compares the defaults in effect through two references to one object type.
	 *
	 * @return the first attribute on which they contradict or cannot be compared, in the
	 *         order of a's defaults; null when they agree on every attribute both give
	 *         a value
	 */
	public static Conflict compare(Resolved a, Resolved b) {
		for (Map.Entry<String, Value> e : a.values.entrySet()) {
			Value va = e.getValue();
			Value vb = b.values.get(e.getKey());
			if (vb == null) {
				// a default on an aggregate gives a value to the attributes under it too
				for (Map.Entry<String, Value> f : b.values.entrySet()) {
					if (isUnder(f.getKey(), e.getKey()))
						return undecided(a, b, e.getKey(), a, va);
					if (isUnder(e.getKey(), f.getKey()))
						return undecided(a, b, f.getKey(), b, f.getValue());
				}
				continue;
			}
			if (va.val == null)
				return undecided(a, b, e.getKey(), a, va);
			if (vb.val == null)
				return undecided(a, b, e.getKey(), b, vb);
			boolean equal;
			try {
				equal = va.val.Equal(vb.val).toBool();
			} catch (RuntimeException ex) {
				return undecided(a, b, e.getKey(), a, new Value(va.def, va.target, null,
					cause(ex, "its value cannot be compared with that of the other default")));
			}
			if (!equal)
				return new Conflict(e.getKey(), false, "the default constraints of " + a.label + " and " + b.label
					+ " contradict on '" + e.getKey() + "'");
		}
		if (!a.unknown.isEmpty() && !b.values.isEmpty())
			return undecided(a, b, attributeText(a.unknown.get(0)), a, a.unknown.get(0));
		if (!b.unknown.isEmpty() && !a.values.isEmpty())
			return undecided(a, b, attributeText(b.unknown.get(0)), b, b.unknown.get(0));
		return null;
	}

	/** True when the attribute at path is under the aggregate at aggregate, both paths from one object. */
	private static boolean isUnder(String path, String aggregate) {
		return aggregate.isEmpty() || path.startsWith(aggregate + ".") || path.startsWith(aggregate + "[");
	}

	private static Conflict undecided(Resolved a, Resolved b, String attribute, Resolved side, Value v) {
		return new Conflict(attribute, true, "the default constraints of " + a.label + " and " + b.label
			+ " cannot be compared on '" + attribute + "': " + v.def.constraint.defaultText() + " of " + side.label
			+ " gives no value to compare (" + v.why + ")");
	}

	private static String attributeText(Value v) {
		return v.def.constraint.attribute().getText();
	}

	/**
	 * PSS 3.1 Section 13.1.11 h): the references to one flow object whose defaults
	 * contradict cannot refer to it. Compares the defaults of every two references in
	 * refs and stops with the first conflict. A reference without defaults in effect
	 * agrees with every other one, so it takes part in no pair.
	 *
	 * @param refs   references bound to one flow object
	 * @param holder the instance whose path the names of the references start after, or null
	 * @param where  "file:line:col: " of the statement that makes them refer to one object, or ""
	 * @param text   that statement as written, or null for none
	 */
	public static void check(List<PSSFlowRefInst> refs, PSSInst holder, String where, String text) {
		check(refs, holder, where, text, false);
	}

	/**
	 * check(refs, holder, where, text), where a conflict is reported with the bind
	 * statement that bound the later of the two references when bySource is set and that
	 * reference has one: that statement made them refer to one object.
	 */
	private static void check(List<PSSFlowRefInst> refs, PSSInst holder, String where, String text,
			boolean bySource) {
		if (refs.size() < 2)
			return;
		List<Resolved> resolved = new ArrayList<Resolved>();
		List<PSSFlowRefInst> of_resolved = new ArrayList<PSSFlowRefInst>();
		Set<String> names = new HashSet<String>();
		for (PSSFlowRefInst r : refs) {
			String name = name(r, holder);
			// each traversal of one action handle has references of its own, with one name
			boolean again = !names.add(name) && r.getParent() != null;
			Resolved res = of(r, name);
			if (res.isEmpty())
				continue;
			if (again)
				res.label += " of another traversal of '" + name(r.getParent(), holder) + "'";
			resolved.add(res);
			of_resolved.add(r);
		}
		// The sets of one signature compare alike with every set: the pairs of signatures
		// are compared once each, on their first sets, a signature with itself included (a
		// set with an aggregate or an open value cannot be compared even with an equal one).
		HashMap<Signature, Integer> index = new HashMap<Signature, Integer>();
		List<List<Integer>> of = new ArrayList<List<Integer>>();
		int[] sig = new int[resolved.size()];
		for (int i = 0; i < resolved.size(); i++) {
			Signature s = resolved.get(i).signature();
			Integer k = index.get(s);
			if (k == null) {
				k = of.size();
				index.put(s, k);
				of.add(new ArrayList<Integer>());
			}
			of.get(k).add(i);
			sig[i] = k;
		}
		HashMap<Long, Boolean> conflicts = new HashMap<Long, Boolean>();
		// the first pair in the order of refs that conflicts, as comparing every pair finds it
		for (int i = 0; i < resolved.size(); i++) {
			int best = -1;
			for (int t = 0; t < of.size(); t++) {
				int a = Math.min(of.get(sig[i]).get(0), of.get(t).get(0));
				int b = Math.max(of.get(sig[i]).get(0), of.get(t).get(0));
				Boolean c = conflicts.get(((long) a << 32) | b);
				if (c == null) {
					c = compare(resolved.get(a), resolved.get(b)) != null;
					conflicts.put(((long) a << 32) | b, c);
				}
				if (!c)
					continue;
				int j = nextAfter(of.get(t), i);
				if (j >= 0 && (best < 0 || j < best))
					best = j;
			}
			if (best >= 0) {
				PSSFlowRefInst later = of_resolved.get(best);
				if (bySource && later.getBindWhere() != null)
					report(conflict(resolved.get(i), resolved.get(best)), later.getBindWhere(), later.getBindText());
				else
					report(conflict(resolved.get(i), resolved.get(best)), where, text);
			}
		}
	}

	/** compare(a, b) of two sets that conflict by their signatures. */
	private static Conflict conflict(Resolved a, Resolved b) {
		Conflict c = compare(a, b);
		if (c == null)
			PSSMessage.Fatal("defaults with conflicting signatures compare equal: " + a.label + ", " + b.label);
		return c;
	}

	/** The first index in ascending after i, or -1. */
	private static int nextAfter(List<Integer> ascending, int i) {
		int k = Collections.binarySearch(ascending, i + 1);
		if (k < 0)
			k = -k - 1;
		return k < ascending.size() ? ascending.get(k) : -1;
	}

	private static void report(Conflict c, String where, String text) {
		String msg = where + c.text();
		if (!c.undecided)
			msg += ", so they cannot refer to the same object";
		PSSMessage.Error("PSS 3.1 Section 13.1.11", text == null ? msg : msg + ": '" + text + "'");
	}

	/**
	 * Checks the references of the flow objects that the bind statements of the activity
	 * of action made, when the evaluation of the activity is complete: every traversal
	 * statement of the activity has attached the default constraints of its with block
	 * and recorded its traversal, so the defaults of the references are final. All
	 * references of each object are compared, whether or not their actions are traversed.
	 * The objects are checked in the order the bind statements first bound references to
	 * them, and a conflict is reported with the bind statement that bound the later of the
	 * two references, which made them refer to one object.
	 *
	 * @param action an action whose activity has been evaluated
	 */
	public static void checkBinds(PSSActionInst action) {
		for (PSSStructInst object : action.takeBoundObjects()) {
			String where = object.getBindWhere();
			check(object.getReferences(), object.getParent(), where == null ? "" : where, object.getBindText(), true);
		}
	}

	/**
	 * Checks, before action is solved, the references to each flow object of action
	 * that take part in the scenario (see PSSActionInst.isInScenario): the solve applies
	 * the defaults of all of them. A reference takes part once its traversal is recorded,
	 * when the with block of the traversal is attached, so its defaults are final; each
	 * one is compared with the others once (see PSSStructInst.getCompared). A conflict is
	 * reported with the bind statement that bound the reference compared last, or else
	 * with the one that made the object, or else with the declaration of that reference.
	 *
	 * @param action an action about to be solved
	 */
	public static void checkReferences(PSSActionInst action) {
		for (PSSStructInst object : objects(action))
			checkScenario(object);
	}

	private static void checkScenario(PSSStructInst object) {
		Compared compared = object.getCompared();
		List<PSSFlowRefInst> refs = object.getReferences();
		for (int i = compared.head; i < refs.size(); i++) {
			PSSFlowRefInst r = refs.get(i);
			if (compared.contains(r) || !inScenario(r))
				continue;
			Resolved res = of(r, "");
			if (!res.isEmpty()) {
				// the reference compared first whose defaults conflict with those of r
				PSSFlowRefInst e = compared.firstConflict(res);
				if (e != null) {
					Resolved other = compared.get(e);
					other.label = label(e, object);
					res.label = label(r, object);
					String where = object.getBindWhere();
					if (r.getBindWhere() != null)
						report(conflict(other, res), r.getBindWhere(), r.getBindText());
					else if (where != null)
						report(conflict(other, res), where, object.getBindText());
					else
						report(conflict(other, res), r.getDeclWhere(), r.getDeclText());
				}
			}
			compared.add(r, res);
		}
		while (compared.head < refs.size() && compared.contains(refs.get(compared.head)))
			compared.head++;
	}

	/**
	 * PSS 3.1 Section 13.1.11 h), for an input r that is to read object unchanged: the
	 * first reference to object whose defaults contradict those of r, or cannot be
	 * compared with them. The references compared in the scenario are taken from the
	 * object's record, one per signature; the others are compared one by one. Nothing is
	 * added to the record: the solve of r's action adds r (see checkReferences).
	 *
	 * @param object a flow object, which r refers to
	 * @param r      an input, not in the object's record
	 * @return the conflict, or null when none
	 */
	public static Conflict conflictWith(PSSStructInst object, PSSFlowRefInst r) {
		Resolved own = of(r, r.getHierarchyId());
		if (own.isEmpty())
			return null;
		Compared compared = object.getCompared();
		PSSFlowRefInst e = compared.firstConflict(own);
		if (e != null) {
			Resolved other = compared.get(e);
			other.label = "'" + e.getHierarchyId() + "'";
			return compare(other, own);
		}
		for (PSSFlowRefInst q : object.getReferences()) {
			if (q == r || compared.contains(q))
				continue;
			Conflict c = compare(of(q, q.getHierarchyId()), own);
			if (c != null)
				return c;
		}
		return null;
	}

	/**
	 * PSS 3.1 Section 13.1.11 a), "The equality shall hold", for an input r that is to read
	 * its object unchanged: no solve of r's action applies the defaults in effect through
	 * r, so each must already hold on the values of the object.
	 *
	 * @param r an input bound to a flow object whose values are solved
	 * @return why a default does not hold or cannot be evaluated on those values, or null
	 *         when all hold
	 */
	public static String holdOn(PSSFlowRefInst r) {
		Resolved own = of(r, r.getHierarchyId());
		if (!own.unknown.isEmpty())
			return own.unknown.get(0).def.constraint.defaultText() + " cannot be evaluated on its values";
		for (Value v : own.values.values()) {
			if (v.val == null)
				return v.def.constraint.defaultText() + " cannot be evaluated on its values";
			boolean holds;
			try {
				holds = v.target.toVal().Equal(v.val).toBool();
			} catch (RuntimeException ex) {
				return v.def.constraint.defaultText() + " cannot be evaluated on its values";
			}
			if (!holds)
				return v.def.constraint.defaultText() + " does not hold on its values";
		}
		return null;
	}

	private static boolean inScenario(PSSFlowRefInst r) {
		return r.getParent() instanceof PSSActionInst && ((PSSActionInst) r.getParent()).isInScenario();
	}

	/**
	 * The label of r, a reference to object that takes part in the scenario, as check
	 * names it among those references.
	 */
	private static String label(PSSFlowRefInst r, PSSStructInst object) {
		PSSInst holder = object.getParent();
		String name = name(r, holder);
		for (PSSFlowRefInst q : object.getReferences()) {
			if (q == r)
				break;
			if (inScenario(q) && name(q, holder).equals(name) && r.getParent() != null)
				return "'" + name + "' of another traversal of '" + name(r.getParent(), holder) + "'";
		}
		return "'" + name + "'";
	}

	/** The flow objects the references of action are bound to, in the order of the references. */
	private static Set<PSSStructInst> objects(PSSActionInst action) {
		// instances compare by identity
		Set<PSSStructInst> out = new LinkedHashSet<PSSStructInst>();
		for (PSSInst child : action.getInsts()) {
			if (child instanceof PSSFlowRefInst && ((PSSFlowRefInst) child).getVar() instanceof PSSStructInst)
				out.add((PSSStructInst) ((PSSFlowRefInst) child).getVar());
		}
		return out;
	}

	/**
	 * The name of ref in a message: its path from holder when holder contains it, its
	 * hierarchical path otherwise.
	 *
	 * @param ref    a reference, or the action that holds one
	 * @param holder an instance, or null
	 * @return the name
	 */
	public static String name(PSSInst ref, PSSInst holder) {
		String path = ref.getHierarchyId();
		if (holder != null) {
			String prefix = holder.getHierarchyId() + ".";
			if (path.startsWith(prefix) && PSSDefault.isUnder(ref, holder))
				return path.substring(prefix.length());
		}
		return path;
	}

	/**
	 * The reference of action through which constraint names its attribute: the first
	 * name of the hierarchical_id, when it names a flow object reference of action.
	 *
	 * @return the reference, or null
	 */
	static PSSFlowRefInst through(PSSInst action, PSSExpressionConstraint constraint) {
		if (!(constraint.attribute() instanceof PSSMemberPathElemExpression))
			return null;
		PSSInst first;
		try {
			first = ((PSSMemberPathElemExpression) constraint.attribute()).firstInstance(action);
		} catch (RuntimeException e) {
			return null;
		}
		if (first instanceof PSSFlowRefInst && first.getParent() == action)
			return (PSSFlowRefInst) first;
		return null;
	}

	/**
	 * Adds the default constraints of action (its type, then the with block of its
	 * traversal) that name an attribute through ref.
	 *
	 * @param level the level of action as a context
	 */
	static void addActionDefaults(PSSActionInst action, PSSFlowRefInst ref, PSSStructInst object, int level,
			List<PSSDefault> out) {
		for (PSSExpressionConstraint c : actionDefaults(action, ref))
			out.add(new PSSDefault(action, c, object, ref, level));
	}

	/**
	 * The default constraints of action (its type, then the with block of its traversal)
	 * that name an attribute through ref, in that order.
	 */
	static List<PSSExpressionConstraint> actionDefaults(PSSActionInst action, PSSFlowRefInst ref) {
		List<PSSExpressionConstraint> out = new ArrayList<PSSExpressionConstraint>();
		PSSModel type = action.getTypeDecl();
		if (type instanceof PSSActionModel)
			addThrough(action, ((PSSActionModel) type).getDefaultConstraint(), ref, out);
		addThrough(action, action.getDefaultConstraintList(), ref, out);
		return out;
	}

	private static void addThrough(PSSActionInst action, PSSConstraintList list, PSSFlowRefInst ref,
			List<PSSExpressionConstraint> out) {
		for (int i = 0; i < list.size(); i++) {
			PSSExpressionConstraint c = (PSSExpressionConstraint) list.get(i);
			if (through(action, c) == ref)
				out.add(c);
		}
	}

	/**
	 * Adds the default constraints of the type of object, which ref refers to, and of
	 * the struct types of its random parts, as a solve that randomizes the object adds them.
	 */
	private static void addTypeDefaults(PSSFlowRefInst ref, PSSStructInst object, List<PSSDefault> out) {
		addAll(ref, object.getTypeModel().getDefaultConstraint(), object, out);
		addParts(object.getInsts(), object, out);
	}

	private static void addParts(List<PSSInst> parts, PSSStructInst object, List<PSSDefault> out) {
		for (PSSInst part : parts) {
			if (!part.isRand())
				continue;
			if (part instanceof PSSStructInst) {
				addAll(part, ((PSSStructInst) part).getTypeModel().getDefaultConstraint(), object, out);
				addParts(part.getInsts(), object, out);
			} else if (part instanceof PSSArrayInst) {
				addParts(((PSSArrayInst) part).elements(), object, out);
			} else if (part instanceof PSSListInst) {
				addParts(((PSSListInst) part).elements(), object, out);
			}
		}
	}

	private static void addAll(PSSInst ctx, PSSConstraintList list, PSSStructInst object, List<PSSDefault> out) {
		for (int i = 0; i < list.size(); i++)
			out.add(new PSSDefault(ctx, (PSSExpressionConstraint) list.get(i), object, null, PSSDefault.depthLevel(ctx)));
	}

	/**
	 * Resolves the defaults of one reference: rules d) and e), each default value
	 * constraint in effect with the value of its constant expression. A default whose
	 * condition or attribute cannot be evaluated leaves open the attributes it may
	 * decide: they cannot be compared. The attribute is resolved from the hierarchical_id
	 * alone, so a default whose value or condition cannot be evaluated leaves open only
	 * its own attribute (and those under it); one whose attribute cannot be resolved may
	 * decide any attribute, and cannot be compared with any default of the other side.
	 */
	private static Resolved resolve(List<PSSDefault> all, PSSStructInst object, String name) {
		List<PSSDefault> active = new ArrayList<PSSDefault>();
		IdentityHashMap<PSSDefault, PSSInst> targets = new IdentityHashMap<PSSDefault, PSSInst>();
		List<Value> open = new ArrayList<Value>();
		for (PSSDefault d : all) {
			PSSInst target = null;
			RuntimeException unresolved = null;
			try {
				target = attribute(d);
			} catch (RuntimeException e) {
				unresolved = e;
			}
			try {
				if (!d.constraint.isActive(d.ctx))
					continue;
			} catch (RuntimeException e) {
				open.add(new Value(d, target, null, notConstant("condition", e)));
				continue;
			}
			if (unresolved != null) {
				open.add(new Value(d, null, null, cause(unresolved)));
				continue;
			}
			targets.put(d, target);
			active.add(d);
		}
		Set<PSSDefault> in_effect = PSSDefault.inEffect(active, targets);

		Resolved res = new Resolved(name);
		for (PSSDefault d : active) {
			if (d.isDisable() || !in_effect.contains(d))
				continue;
			PSSInst target = targets.get(d);
			String path = path(target, object);
			if (path == null) {
				res.unknown.add(new Value(d, target, null, "its attribute is not part of the object"));
			} else if (!(target instanceof PSSIScalarInst)) {
				res.values.put(path, new Value(d, target, null, "its attribute is an aggregate"));
			} else {
				try {
					PSSVal val = d.constraint.defaultValue().eval(d.ctx);
					String why = mixed(target, val);
					res.values.put(path, new Value(d, target, why == null ? val : null, why));
				} catch (RuntimeException e) {
					res.values.put(path, new Value(d, target, null, notConstant("value", e)));
				}
			}
		}
		for (Value v : open) {
			String path = v.target == null ? null : path(v.target, object);
			if (path == null) {
				res.unknown.add(v);
				continue;
			}
			// it may remove, or override, the defaults on the attributes under its own
			for (Map.Entry<String, Value> e : res.values.entrySet()) {
				if (PSSDefault.isUnder(e.getValue().target, v.target))
					e.setValue(v);
			}
			if (!v.def.isDisable())
				res.values.putIfAbsent(path, v);
		}
		return res;
	}

	/**
	 * PSS 3.1 Section 8.5.3 defines '==' on two strings or on two operands of other
	 * types, so a default that gives a string attribute a value that is not a string, or
	 * another attribute a string, gives no value to compare.
	 *
	 * @return why val is no value for target, or null when it is one
	 */
	private static String mixed(PSSInst target, PSSVal val) {
		boolean string = val instanceof PSSStringVal;
		if (target instanceof PSSStringInst == string)
			return null;
		return string ? "its value is a string and its attribute is not" : "its attribute is a string and its value is not";
	}

	/**
	 * The attribute that the hierarchical_id of d names, as PSSDefault.target() gives it,
	 * resolved from the hierarchical_id alone: the value of a default value constraint is
	 * evaluated apart (see resolve).
	 */
	private static PSSInst attribute(PSSDefault d) {
		PSSInst target = d.constraint.attribute().getInsts(d.ctx).get(0);
		if (target instanceof PSSFlowRefInst && ((PSSFlowRefInst) target).isBound())
			return ((PSSFlowRefInst) target).getVar();
		return target;
	}

	/** The reason a default gives no value to compare when its part (condition or value) cannot be evaluated. */
	private static String notConstant(String part, RuntimeException e) {
		return "its " + part + " cannot be evaluated as a constant expression before the solve (" + cause(e) + ")";
	}

	/**
	 * The cause of a failed evaluation, for a message. The evaluator reports what it
	 * finds wrong with an expression as a PSSException; a NullPointerException comes from
	 * an instance the expression reads that the context of the comparison does not hold
	 * (e.g. the component of a candidate action type that inference has not placed), and
	 * its Java text means nothing to the user; any other failure is reported with its own
	 * text. Package-private so that a unit test can give it each kind of failure, which
	 * a model reaches only through costly or contrived expressions.
	 */
	static String cause(RuntimeException e) {
		if (e instanceof NullPointerException)
			return "it reads an instance that does not exist when the references are compared";
		String msg = e.getMessage();
		if (msg == null || msg.isEmpty())
			return e.getClass().getSimpleName();
		return msg;
	}

	/** The text of e when the evaluator reported it (see cause(RuntimeException)), else other. */
	private static String cause(RuntimeException e, String other) {
		String msg = e.getMessage();
		if (e instanceof PSSException && msg != null && !msg.isEmpty())
			return msg;
		return other;
	}

	/**
	 * The path of attribute from object, as "v", "s.x" or "arr[1].x"; "" for the object
	 * itself, null when attribute is not part of object.
	 */
	static String path(PSSInst attribute, PSSInst object) {
		Deque<String> parts = new ArrayDeque<String>();
		PSSInst x = attribute;
		while (x != object) {
			if (x == null)
				return null;
			parts.addFirst(x.getId());
			// an element of an array or list has no parent, and its name starts with the
			// name of the collection, which is left out
			if (x.getParent() == null) {
				while (x != null && x.getParent() == null)
					x = x.getContainer();
				if (x == null)
					return null;
			}
			x = x.getContainer();
		}
		return String.join(".", parts);
	}
}

package pssgen.inst;

import java.util.*;

import pssgen.activity.PSSTraversalList;
import pssgen.model.PSSExecKind;
import pssgen.model.PSSLexicalScope;
import pssgen.model.PSSModel;
import pssgen.solver.PSSConstraintList;
import pssgen.solver.PSSDomain;
import pssgen.solver.PSSSolver;
import pssgen.util.PSSMessage;
import pssgen.util.PSSRun;
import pssgen.value.PSSVal;

public class PSSInst {

	abstract class NativeMethod {

		String m_name;

		int m_nargs;

		/** true for a method that changes the instance, which a constant does not allow */
		final boolean m_mutates;

		/**
		 * Constructs a native method.
		 *
		 * @param name    the name of the method
		 * @param nargs   the number of arguments, -1 if the function is variadic
		 * @param mutates true if the method changes the instance it is called on
		 */
		public NativeMethod(String name, int nargs, boolean mutates) {
			m_name = name;
			m_nargs = nargs;
			m_mutates = mutates;
		}

		protected abstract PSSInst doEval(List<PSSVal> args);

		public PSSInst eval(List<PSSVal> args) {
			if (m_nargs >= 0 && args.size() != m_nargs) {
				PSSMessage.Fatal(
						"Mismatched number of parameters to " + getId() + "." + m_name + " (expected = " + m_nargs
								+ ", actual = "
								+ args.size() + ").");
			}
			return doEval(args);
		}

	}

	private String m_id;
	private PSSInst m_parent;
	private String m_type;
	private PSSModel m_type_decl;
	private boolean m_constant;
	private boolean m_rand;
	private boolean m_initialized;

	private boolean m_traversed;
	private ArrayList<PSSInst> m_insts;
	Map<String, NativeMethod> m_native_methods = new HashMap<String, NativeMethod>();

	/** {@code true} if this instance is read-only */
	boolean m_readonly;

	/** "iterator" or "index" for a variable of a procedural foreach statement, else null */
	private String m_foreach_variable;

	/**
	 * how many procedural foreach statements iterate this collection now, and the
	 * collection as the outermost writes it; run-time state of the statements
	 */
	private transient int m_foreach_count;
	private transient String m_foreach_text;

	/** the run of a root instance (see {@link #run()}); null below the root */
	private PSSRun m_run;

	/** for the value of a static constant: the constant's name (see {@link #constOf()}) */
	private String m_const_of;

	/**
	 * true for a field that a component data declaration declares (see
	 * {@link #componentField()}); run-time state that the component's instantiation sets
	 */
	private transient boolean m_component_field;

	/** true for a component data field declared mutable (see {@link #isMutableField()}) */
	private boolean m_mutable;

	/**
	 * the instance that holds this one without being its parent: the array, list,
	 * set or map of an element, the function invocation of a return value
	 */
	private PSSInst m_owner;

	// buildin type
	public PSSInst(String id, String type, boolean rand) {
		m_id = id;
		m_type = type;
		m_rand = rand;
		m_initialized = false;
		m_insts = new ArrayList<PSSInst>();
	}

	// non-buildin type
	public PSSInst(String id, String type, PSSModel type_decl, boolean rand) {
		m_id = id;
		m_type = type;
		m_type_decl = type_decl;
		m_rand = rand;
		m_initialized = false;
		m_traversed = false;
		m_insts = new ArrayList<PSSInst>();
	}

	public PSSInst addInst(PSSInst inst) {
		m_insts.add(inst);
		inst.m_parent = this;
		return inst;
	}

	/** Makes this instance the parent of inst without listing inst among its children. */
	void holdUnlisted(PSSInst inst) {
		inst.m_parent = this;
	}

	public void removeInst(PSSInst inst) {
		m_insts.remove(inst);
	}

	/**
	 * Puts inst in the place of the child old; old keeps this instance as its parent.
	 *
	 * @param old  a child of this instance
	 * @param inst the instance that takes its place
	 */
	public void replaceInst(PSSInst old, PSSInst inst) {
		m_insts.set(m_insts.indexOf(old), inst);
		inst.m_parent = this;
	}

	public boolean isTraversed() {
		return m_traversed;
	}

	public boolean isComponent() {
		return false;
	}

	/**
	 * Returns the value an empty aggregate literal assigns to this instance, or null
	 * when this instance is not a list, set or map.
	 */
	public PSSVal emptyCollectionVal() {
		return null;
	}

	/**
	 * Returns the instance that this static member of a type or package stands for.
	 *
	 * @param run the run the lookup belongs to, or null outside a run
	 * @return the instance, or null when it cannot be given a value
	 */
	public PSSInst resolveStatic(PSSRun run) {
		return this;
	}

	public void setTraversed() {
		m_traversed = true;
	}

	/**
	 * Returns the root instance of this one.
	 *
	 * @return the root instance of this one
	 */
	public PSSInst getRoot() {
		PSSInst root = this;
		while (root.m_parent != null)
			root = root.m_parent;
		return root;
	}

	/**
	 * Returns the run this instance belongs to: the run set on the nearest instance
	 * on the way to the root, which goes to the parent, or to the owner of an
	 * instance without a parent.
	 *
	 * @return the run of this instance
	 * @throws IllegalStateException if neither this instance nor an instance
	 *                               containing it has a run
	 */
	public PSSRun run() {
		for (PSSInst i = this; i != null; i = i.m_parent != null ? i.m_parent : i.m_owner) {
			if (i.m_run != null)
				return i.m_run;
		}
		throw new IllegalStateException("instance '" + m_id + "' belongs to no run");
	}

	/**
	 * Returns the run this instance belongs to, as {@link #run()} does, or null when
	 * neither this instance nor an instance containing it has a run.
	 *
	 * @return the run of this instance, or null
	 */
	public PSSRun runOrNull() {
		for (PSSInst i = this; i != null; i = i.m_parent != null ? i.m_parent : i.m_owner) {
			if (i.m_run != null)
				return i.m_run;
		}
		return null;
	}

	/**
	 * Sets the run of a root instance, or of an instance that has no parent while it
	 * is in use (a function invocation of a package function).
	 *
	 * @param run the run
	 */
	public void setRun(PSSRun run) {
		m_run = run;
	}

	/**
	 * Sets the instance that holds this one without being its parent (see
	 * {@link #run()}).
	 *
	 * @param owner the holding instance
	 */
	public void setOwner(PSSInst owner) {
		m_owner = owner;
	}

	/**
	 * Returns the descendants of this instance.
	 *
	 * @return the descendants of this instance: the children in declaration
	 *         order, then the descendants of each child in the same order
	 */
	public Set<PSSInst> getDescendants() {
		Set<PSSInst> res = new LinkedHashSet<PSSInst>();
		res.addAll(m_insts);
		for (PSSInst child : m_insts) {
			res.addAll(child.getDescendants());
		}
		return res;
	}

	public String getHierarchyId() {
		if (m_parent != null) {
			return m_parent.getHierarchyId() + "." + m_id;
		} else {
			return getId();
		}
	}

	/**
	 * The name of this instance in an error message: its hierarchical path, in which a
	 * flow object, an instance without a name of its own, is named by a reference to it
	 * (see PSSStructInst), an inferred action is named under the action whose activity
	 * it completes (see PSSActionInst), and an element of an array or list, whose id
	 * holds the name of the collection and the index, follows the path of the parent of
	 * the collection.
	 *
	 * @return the name
	 */
	public String getMessageId() {
		PSSInst i = this;
		while (i.m_parent == null && (i.m_owner instanceof PSSArrayInst || i.m_owner instanceof PSSListInst))
			i = i.m_owner;
		return i.m_parent != null ? i.m_parent.getMessageId() + "." + getId() : getId();
	}

	/**
	 * The path of this instance as an [INT-OVERFLOW] warning names it: getMessageId
	 * without the empty name of the scope of an exec block, in which a local variable is
	 * declared.
	 *
	 * @return the path
	 */
	public String getWarningPath() {
		return getMessageId().replaceAll("\\.\\.+", ".");
	}

	/**
	 * Returns the type model of this instance.
	 *
	 * @return the type model of this instance
	 */
	public PSSModel getTypeModel() {
		return m_type_decl;
	}

	protected PSSInst findChild(String id) {
		for (int i = 0; i < m_insts.size(); i++) {
			PSSInst child = m_insts.get(i);
			if (child.m_id.equals(id)) {
				return child;
			}
		}
		return null;
	}

	/** Returns the nearest component instance at or above this one, or null. */
	public PSSInst getComponentInst() {
		if (m_parent != null) {
			return m_parent.getComponentInst();
		}
		return null;
	}

	public PSSInst findInstanceUnder(String hierarchy_id) {
		String[] tokens = hierarchy_id.split("\\.", 2);

		PSSInst result = findChild(tokens[0]);

		if (result != null) {
			if (tokens.length <= 1) {
				return result;
			} else {
				return result.findInstanceUnder(tokens[1]);
			}
		}

		return null;
	}

	/**
	 * The type model whose declarations are in scope at this instance: the type model of
	 * this instance or, for an instance without one, such as the scope of a nested
	 * procedural statement, that of its nearest ancestor that has one; null when no
	 * ancestor has one.
	 */
	public PSSModel scopeModel() {
		PSSModel m = null;
		PSSInst base = this;
		while (m == null && base != null) {
			m = base.getTypeModel();
			base = base.m_parent;
		}
		return m;
	}

	/**
	 * The lexical scope of the code evaluated at this instance (PSS 3.1 Section 18.1.3),
	 * which tells the imports a name written there sees: that of the instance whose type
	 * model {@link #scopeModel} gives, unless that instance names one itself.
	 *
	 * @return the scope, or null when none is known
	 */
	public PSSLexicalScope lexicalScope() {
		PSSInst base = this;
		while (base != null && base.getTypeModel() == null)
			base = base.m_parent;
		if (base == null)
			return null;
		PSSLexicalScope own = base.ownLexicalScope();
		return own != null ? own : base.getTypeModel().lexical();
	}

	/**
	 * The lexical scope of the code evaluated at this instance when its type model does
	 * not tell it, as for a package, which several lexical scopes declare.
	 *
	 * @return the scope, or null to take that of the type model
	 */
	protected PSSLexicalScope ownLexicalScope() {
		return null;
	}

	/**
	 * Finds the static constant or enum item named hierarchiy_id from the scope of this
	 * instance outward.
	 *
	 * @param hierarchiy_id the name
	 * @return the instance, or null
	 */
	public PSSInst findStaticInst(String hierarchiy_id) {
		return findStaticInst(hierarchiy_id, null);
	}

	/**
	 * Finds the static constant or enum item named hierarchiy_id from the scope of this
	 * instance outward, with the imports in effect in the lexical scope lex.
	 *
	 * @param hierarchiy_id the name
	 * @param lex           the lexical scope the name is written in; null for that of
	 *                      this instance
	 * @return the instance, or null
	 */
	public PSSInst findStaticInst(String hierarchiy_id, PSSLexicalScope lex) {
		PSSInst res = null;
		PSSModel m = scopeModel();
		if (lex == null)
			lex = lexicalScope();
		PSSRun run = runOrNull();
		while (m != null) {
			res = m.findStaticInst(hierarchiy_id, run, lex);
			if (res != null)
				break;
			m = m.getParent();
		}
		return res;
	}

	/**
	 * Resolves a path used at this instance (see {@link PSSScope}).
	 *
	 * @param hierarchy_id a path of tokens separated by dots
	 * @param context      where the path is used
	 * @return the instance the path names, or null
	 */
	public final PSSInst findInstance(String hierarchy_id, PSSScope.Context context) {
		return findInstance(hierarchy_id, context, null);
	}

	/**
	 * Resolves a path used at this instance (see {@link PSSScope}).
	 *
	 * @param hierarchy_id a path of tokens separated by dots
	 * @param context      where the path is used
	 * @param lex          the lexical scope the path is written in, which tells the
	 *                     imports a static name sees; null for that of this instance
	 * @return the instance the path names, or null
	 */
	public PSSInst findInstance(String hierarchy_id, PSSScope.Context context, PSSLexicalScope lex) {
		return PSSScope.resolve(this, hierarchy_id, context, lex);
	}

	/**
	 * Explains why a name used at this instance is not found when an action that
	 * traverses this one declares it (see {@link PSSScope#hiddenByTraversal}).
	 *
	 * @param id      the name, a single token
	 * @param context where the name is used
	 * @return the explanation, or null
	 */
	public String hiddenByTraversal(String id, PSSScope.Context context) {
		return PSSScope.hiddenByTraversal(this, id, context);
	}

	public void init_up() {
		PSSMessage.Fatal(getClass().getSimpleName() + "::init_up is not implemented");
	}

	public void init_down() {
		PSSMessage.Fatal(getClass().getSimpleName() + "::init_down is not implemented");
	}

	/**
	 * Access the element at a specified index via "[]" operator.
	 *
	 * @param index an index
	 * @return
	 */
	public PSSInst indexOf(PSSVal index) {
		PSSMessage.Fatal(getClass().getSimpleName() + "::indexOf is not implemented");
		return null;
	}

	public PSSDomain getInitDomain() {
		PSSMessage.Fatal(getClass().getSimpleName() + "::getInitDomain is not implemented");
		return null;
	}

	public void assignDomain(PSSDomain domain) {
		PSSMessage.Fatal(getClass().getSimpleName() + "::assignDomain is not implemented");
	}

	/** The current solution domain of a scalar field; null for an instance without one. */
	public PSSDomain getDomain() {
		return null;
	}

	/**
	 * Puts back a domain that getDomain() returned. Unlike assignDomain it reports no
	 * empty domain: the domain held before was a valid state.
	 */
	public void restoreDomain(PSSDomain domain) {
	}

	public void randomize() {
		PSSMessage.Fatal(getClass().getSimpleName() + "::randomize is not implemented");
	}

	public void assign(PSSVal val) {
		PSSMessage.Fatal(getClass().getSimpleName() + "::assign is not implemented");
	}

	/**
	 * Makes this instance hold each value assigned to it as given, without the conversion to
	 * its type of PSS 3.1 Section 8.7.2. It is for an instance whose type is taken from a
	 * value rather than from a declaration: a foreach iterator or index declared from the
	 * element it holds, a parameter of a generic type, or the instance a reference without a
	 * declared aggregate type creates for a value. Such a type need not be the type of the
	 * value (a drawn value, an operator result and a cast carry another one), so converting
	 * to it would change the value. An aggregate passes it on to its elements, keys and
	 * values; instances that hold no integer ignore it.
	 */
	public void holdValuesAsGiven() {
	}

	public String toTargetCode() {
		PSSMessage.Fatal(getClass().getSimpleName() + "::toTargetCode is not implemented");
		return "";
	}

	public PSSVal toVal() {
		PSSMessage.Fatal(getClass().getSimpleName() + "::toVal is not implemented");
		return null;
	}

	public PSSConstraintList getConstraintList() {
		PSSMessage.Fatal(getClass().getSimpleName() + "::getConstraintList is not implemented");
		return null;
	}

	public void addTraversal(PSSActionInst inst) {
		PSSMessage.Fatal(getClass().getSimpleName() + "::addTraversal is not implemented");
	}

	public void addSequentialTraversal(PSSActionInst inst) {
		PSSMessage.Fatal(getClass().getSimpleName() + "::addSequentialTraversal is not implemented");
	}

	/** The traversals that the activity of the enclosing action records. */
	public PSSTraversalList recordedTraversals() {
		PSSMessage.Fatal(getClass().getSimpleName() + "::recordedTraversals is not implemented");
		return null;
	}

	/**
	 * Traverses the sub-actions that the activity of the enclosing action has recorded so
	 * far, before an activity expression is evaluated.
	 */
	public void flushTraversals() {
		PSSMessage.Fatal(getClass().getSimpleName() + "::flushTraversals is not implemented");
	}

	public void traverseSubAction() {
		PSSMessage.Fatal(getClass().getSimpleName() + "::traverseSubAction is not implemented");
	}

	public void inferSubAction() {
		PSSMessage.Fatal(getClass().getSimpleName() + "::inferSubAction is not implemented");
	}

	public void inferAction(PSSInst parent) {
		PSSMessage.Fatal(getClass().getSimpleName() + "::inferAction is not implemented");
	}

	public void collectConstraint(PSSSolver solver) {
		PSSMessage.Fatal(getClass().getSimpleName() + "::collectConstraint is not implemented");
	}

	public void execute() {
		PSSMessage.Fatal(getClass().getSimpleName() + "::execute is not implemented");
	}

	public void execute_kind(PSSExecKind kind) {
		PSSMessage.Fatal(getClass().getSimpleName() + "::execute_kind is not implemented");
	}

	/**
	 * Returns {@code true} if this instance is read-only. If an instance is
	 * read-only, it cannot be updated by assignment statements but still can be
	 * updated via {@link #assign(PSSVal)}.
	 *
	 * @return {@code true} if this instance is read-only
	 */
	public boolean isReadOnly() {
		return m_readonly;
	}

	/**
	 * Returns {@code true} if this instance is random variable. If an instance is
	 * random variable, it should warning user if it was updated by assignment statements
	 * in pre_solve block.
	 *
	 * @return {@code true} if this instance is random variable
	 */
	public boolean isRandomable() {
		return m_rand;
	}

	/**
	 * Sets the read-only property of this instance. If an instance is read-only, it
	 * cannot be updated by assignment statements but still can be updated via
	 * {@link #assign(PSSVal)}.
	 *
	 * @param readonly {@code true} to make this instance read-only
	 */
	public void setReadOnly(boolean readonly) {
		m_readonly = readonly;
	}

	/**
	 * Makes this instance the value of a static constant, which is never written
	 * (PSS 3.1 Sections 18.1.1.1 b), 20.7.3).
	 *
	 * @param name the constant's name as messages give it, e.g. "pkg::K"
	 */
	public void setConstOf(String name) {
		m_const_of = name;
	}

	/**
	 * Returns the static constant this instance belongs to: the constant whose value
	 * is this instance, or holds it as an element or field at any depth, also through
	 * a reference such as an aggregate function parameter.
	 * <p>
	 * A reference given a value that is no instance (a literal, a function result)
	 * refers to a temporary that it owns itself, so the walk can come back to an
	 * instance it has seen; it ends there.
	 *
	 * @return the constant's name, or null when this instance is no part of a constant
	 */
	public String constOf() {
		Set<PSSInst> seen = null;
		for (PSSInst i = this; i != null;) {
			if (i.m_const_of != null)
				return i.m_const_of;
			if (i instanceof PSSRefInst) {
				if (seen == null)
					seen = Collections.newSetFromMap(new IdentityHashMap<PSSInst, Boolean>());
				if (!seen.add(i))
					return null;
				i = ((PSSRefInst) i).referenceOrNull();
			} else
				i = i.getContainer();
		}
		return null;
	}

	/** True when this instance is the value of a static constant itself, not a part of it. */
	public boolean isConstValue() {
		return m_const_of != null;
	}

	/**
	 * Makes this instance, which is read-only, the iterator or the index variable of a
	 * procedural foreach statement (PSS 3.1 Section 20.7.8.1 g)), so a write to it or to
	 * a part of it names the rule (see {@link PSSForeachWrite}).
	 *
	 * @param kind "iterator" or "index"
	 */
	public void setForeachVariable(String kind) {
		m_foreach_variable = kind;
		m_readonly = true;
	}

	/**
	 * Marks the start of an iteration of this collection by a procedural foreach
	 * statement, which ends with {@link #endForeach()}; such statements may nest.
	 *
	 * @param text the collection as the statement writes it, which the first of nested
	 *             statements sets
	 */
	public void beginForeach(String text) {
		if (m_foreach_count++ == 0)
			m_foreach_text = text;
	}

	/** Marks the end of an iteration that {@link #beginForeach(String)} started. */
	public void endForeach() {
		if (--m_foreach_count == 0)
			m_foreach_text = null;
	}

	/**
	 * Returns the foreach variable this instance is or is a part of, at any depth (see
	 * {@link #setForeachVariable(String)}), walking the containers as {@link #constOf()}
	 * does.
	 *
	 * @return the variable, or null
	 */
	PSSInst foreachVariableOf() {
		return containing(i -> i.m_foreach_variable != null);
	}

	/** The kind {@link #setForeachVariable(String)} gave this instance, or null. */
	String foreachVariable() {
		return m_foreach_variable;
	}

	/**
	 * Returns this instance, or the instance it refers to through references, when a
	 * procedural foreach statement iterates it now. A part of the collection, an element
	 * or a field of one, is not the collection.
	 *
	 * @return the collection, or null
	 */
	PSSInst iteratedCollection() {
		Set<PSSInst> seen = null;
		PSSInst i = this;
		while (i instanceof PSSRefInst) {
			if (seen == null)
				seen = Collections.newSetFromMap(new IdentityHashMap<PSSInst, Boolean>());
			if (!seen.add(i))
				return null;
			i = ((PSSRefInst) i).referenceOrNull();
		}
		return i != null && i.m_foreach_count > 0 ? i : null;
	}

	/** The collection text {@link #beginForeach(String)} recorded. */
	String foreachText() {
		return m_foreach_text;
	}

	/**
	 * The first of this instance and the instances that hold it, through references
	 * too, that meets p, as {@link #constOf()} walks them.
	 */
	private PSSInst containing(java.util.function.Predicate<PSSInst> p) {
		Set<PSSInst> seen = null;
		for (PSSInst i = this; i != null;) {
			if (p.test(i))
				return i;
			if (i instanceof PSSRefInst) {
				if (seen == null)
					seen = Collections.newSetFromMap(new IdentityHashMap<PSSInst, Boolean>());
				if (!seen.add(i))
					return null;
				i = ((PSSRefInst) i).referenceOrNull();
			} else
				i = i.getContainer();
		}
		return null;
	}

	/**
	 * Makes this instance a field that a component data declaration declares (PSS 3.1
	 * Section 9.1.4.1 e)).
	 *
	 * @param mutable true for a field declared mutable (Section 9.1.6)
	 */
	public void setComponentField(boolean mutable) {
		m_component_field = true;
		m_mutable = mutable;
	}

	/**
	 * Returns the component data field that this instance is, or holds this instance as
	 * an element or a field at any depth; also through a reference such as an aggregate
	 * function parameter. The walk ends at a component, so the fields of an action, a
	 * flow or resource object, a local or a return value are no component data, also
	 * when the action is a child of a component.
	 *
	 * @return the component data field, or null when this instance is no component data
	 */
	public PSSInst componentField() {
		Set<PSSInst> seen = null;
		for (PSSInst i = this; i != null && !(i instanceof PSSComponentInst);) {
			if (i.m_component_field)
				return i;
			if (i instanceof PSSRefInst) {
				if (seen == null)
					seen = Collections.newSetFromMap(new IdentityHashMap<PSSInst, Boolean>());
				if (!seen.add(i))
					return null;
				i = ((PSSRefInst) i).referenceOrNull();
			} else
				i = i.getContainer();
		}
		return null;
	}

	/**
	 * Tells whether this instance is a component data field declared mutable. The
	 * qualifier propagates to the elements and fields of an aggregate at any depth (PSS
	 * 3.1 Section 9.1.6 a)), so a part of this instance is mutable when
	 * {@link #componentField()} returns a mutable field; the fields of a component are
	 * mutable only by their own qualifier (Section 9.1.6 b), c)).
	 *
	 * @return true for a field declared mutable
	 */
	public boolean isMutableField() {
		return m_mutable;
	}

	/**
	 * Returns the path of this instance from the root component, e.g. "pss_top.sub.k";
	 * an element of an array of components is named with its index, "pss_top.t[1].k".
	 *
	 * @return the path
	 */
	public String componentPath() {
		StringBuilder path = new StringBuilder(getId());
		for (PSSInst i = this;;) {
			PSSInst p = i.m_parent;
			// The id of an array element holds the array's name and the index.
			if (p == null && i.m_owner instanceof PSSArrayInst)
				p = i.m_owner.m_parent;
			if (p == null)
				return path.toString();
			path.insert(0, p.getId() + ".");
			i = p;
		}
	}

	/**
	 * Tells whether a native method changes this instance.
	 *
	 * @param name the name of the method
	 * @return true if it does, false if it does not, null when there is no such method
	 */
	public Boolean methodMutates(String name) {
		NativeMethod m = m_native_methods.get(name);
		return m == null ? null : m.m_mutates;
	}

	/**
	 * Registers a native method of this instance.
	 *
	 * @param m
	 */
	protected void addNativeMethod(NativeMethod m) {
		m_native_methods.put(m.m_name, m);
	}

	/**
	 * Invokes exposed methods of this instance.
	 *
	 * @param name the name of the method
	 * @param args the arguments passed to the method
	 * @return the result of the invocation
	 */
	public PSSInst evalMethod(String name, List<PSSVal> args) throws NoSuchMethodException {
		NativeMethod m = m_native_methods.get(name);
		if (m == null)
			throw new NoSuchMethodException();
		return m.eval(args);
	}

	public void dump(String indent) {
		System.out.println(indent + m_id + " <" + m_type + ">" + " " + this.getClass().getSimpleName());
		ArrayList<PSSInst> children = m_insts;
		for (int i = 0; i < children.size(); i++) {
			PSSInst inst = children.get(i);
			inst.dump(indent + "\t");
		}
	}

	public final String getId() {
		// an element of a collection: the collection may name its elements when they are read
		if (m_parent == null && m_owner != null)
			m_owner.nameElements();
		return m_id;
	}

	/**
	 * Gives this instance a new name. An element of an array or list is named after its
	 * collection and its index, so a collection renames its own elements with it.
	 *
	 * @param id the new name
	 */
	void rename(String id) {
		m_id = id;
	}

	/**
	 * Brings the names of the elements this instance holds up to date, before the name of
	 * one is read; nothing to do for an instance whose elements keep their names.
	 */
	void nameElements() {
	}

	public final PSSInst getParent() {
		return m_parent;
	}

	public final String getType() {
		return m_type;
	}

	public final PSSModel getTypeDecl() {
		return m_type_decl;
	}

	public final boolean isConstant() {
		return m_constant;
	}

	public final boolean isRand() {
		return m_rand;
	}

	public final boolean isInitialized() {
		return m_initialized;
	}

	public final void setInitialized(boolean m_initialized) {
		this.m_initialized = m_initialized;
	}

	public final ArrayList<PSSInst> getInsts() {
		return m_insts;
	}

	/**
	 * Returns the instance that holds this one: the parent, or the owner of an
	 * instance without a parent (an array element).
	 *
	 * @return the holding instance, or null for a root
	 */
	public final PSSInst getContainer() {
		return m_parent != null ? m_parent : m_owner;
	}

	/**
	 * True when this instance was told to hold values as given (see holdValuesAsGiven),
	 * so a value it holds need not be of its type. An aggregate passes the flag on to the
	 * elements, keys and values it has and to those it adds, at any depth, so the flag of
	 * the outer instance is that of every depth. False for an instance that ignores it.
	 *
	 * @return whether this instance holds values as given
	 */
	public boolean holdsValuesAsGiven() {
		return false;
	}
}

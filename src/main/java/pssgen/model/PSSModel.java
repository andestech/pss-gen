package pssgen.model;

import java.util.*;

import pssgen.activity.PSSInferredAction;
import pssgen.activity.PSSInferredActionList;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSStaticConstInst;
import pssgen.proc.PSSExecBlock;
import pssgen.solver.PSSConstraint;
import pssgen.solver.PSSConstraintList;
import pssgen.util.PSSMessage;
import pssgen.util.PSSRun;

public class PSSModel {

	private ArrayList<PSSModel> children;
	private PSSModel m_parent;
	private String m_id;
	private String m_hierarchy_id;

	List<PSSInst> m_static_insts;

	/** the first static instance of each id in m_static_insts; built on demand */
	private transient Map<String, PSSInst> m_static_index;
	/** the enum children, in declaration order */
	private final transient List<PSSModel> m_enum_children = new ArrayList<PSSModel>();
	/** the import-statement children: the explicit imports, then the others, each in declaration order */
	private final transient List<PSSImportStmtModel> m_import_children = new ArrayList<PSSImportStmtModel>();

	/** the attributes this type declares private or protected (PSS 3.1 Section 17.4); null while all are public */
	private Map<String, PSSAccess> m_restricted;

	/**
	 * The lexical scope this declaration is written in (see {@link #lexical}); null for a
	 * declaration that is written in the scope of its parent.
	 */
	private transient PSSLexicalScope m_lexical;

	public PSSModel(String id) {
		m_id = id;
		m_hierarchy_id = m_id;
		children = new ArrayList<PSSModel>();
		m_static_insts = new ArrayList<PSSInst>();
	}

	/**
	 * Returns {@code true} if the specified type model is compatible with this type
	 * model.
	 *
	 * @param model a type model
	 * @return {@code true} if the specified type model is compatible with this type
	 *         model
	 */
	public boolean isCompatible(PSSModel model) {
		return false;
	}

	public PSSModel addChild(PSSModel node) {
		children.add(node);
		if (node instanceof PSSEnumModel)
			m_enum_children.add(node);
		else if (node instanceof PSSImportStmtModel) {
			// PSS 3.1 Sections 18.1.3, 18.3 b) 4), c) 2): an explicit import takes
			// precedence over a wildcard import, so the explicit imports are searched first.
			PSSImportStmtModel imp = (PSSImportStmtModel) node;
			int at = m_import_children.size();
			if (imp.isExplicit())
				while (at > 0 && !m_import_children.get(at - 1).isExplicit())
					at--;
			m_import_children.add(at, imp);
		}
		node.m_parent = this;
		if (m_hierarchy_id.equals("")) {
			node.m_hierarchy_id = node.m_id;
		} else {
			node.m_hierarchy_id = this.m_hierarchy_id + "::" + node.m_id;
		}
		return node;
	}

	public void addStaticInst(PSSInst inst) {
		m_static_insts.add(inst);
		if (m_static_index != null)
			m_static_index.putIfAbsent(inst.getId(), inst);
	}

	/**
	 * Returns the static instance (static constant or enum item) named id in this
	 * model, its enums and the packages it imports.
	 *
	 * @param id  the name
	 * @param run the run the lookup belongs to, which a static constant is evaluated
	 *            for; null outside a run
	 * @return the instance, or null
	 */
	public PSSInst findStaticInst(String id, PSSRun run) {
		return findStaticInst(id, run, lexical());
	}

	/**
	 * Returns the static instance named id in this model, its enums and the packages it
	 * imports into the lexical scope lex.
	 *
	 * @param id  the name
	 * @param run the run the lookup belongs to (see {@link #findStaticInst(String, PSSRun)})
	 * @param lex the lexical scope the name is written in (see {@link #applies})
	 * @return the instance, or null
	 */
	public PSSInst findStaticInst(String id, PSSRun run, PSSLexicalScope lex) {
		PSSInst own = findOwnConst(id, run);
		if (own != null)
			return own;
		// PSS 3.1 Sections 18.1.3, 18.3 b) 4) i), c) 2) ii): an explicit import of id names
		// the member it imports, whatever its kind, so no wildcard import is searched for
		// id; a member of another kind is passed over, as a local one is. An enum item is
		// a member of its enum type, not of this model (7.5.1 g)), so it does not hide the
		// name that an explicit import makes visible.
		for (PSSImportStmtModel c : m_import_children)
			if (c.isExplicit() && c.names(id) && applies(c, lex))
				return c.findImportedStatic(id, run);
		for (PSSModel c : m_enum_children) {
			PSSInst inst = c.findStaticInst(id, run);
			if (inst != null)
				return inst;
		}
		// the static constants and enum items of the packages this model wildcard-imports,
		// after its own (18.3 b) 4) ii), c) 2) iii); 18.1.3: a local declaration takes
		// precedence over a wildcard import; a name declared in two wildcard-imported
		// packages is imported from neither). The candidates are found unevaluated, as
		// only the one imported is referenced (18.2 c)).
		PSSInst imported = null;
		for (PSSImportStmtModel c : m_import_children) {
			if (c.isExplicit() || !applies(c, lex))
				continue;
			PSSInst inst = PSSStaticConstInst.unevaluated(() -> c.findImportedStatic(id, run));
			if (inst != null && imported != null && inst != imported)
				return null;
			if (inst != null)
				imported = inst;
		}
		return imported == null ? null : imported.resolveStatic(run);
	}

	/**
	 * Returns the static constant or enum item named id that this model declares
	 * itself or in an enum it declares, not one it imports.
	 *
	 * @param id  the name
	 * @param run the run the lookup belongs to (see {@link #findStaticInst})
	 * @return the instance, or null
	 */
	PSSInst findOwnStaticInst(String id, PSSRun run) {
		PSSInst own = findOwnConst(id, run);
		if (own != null)
			return own;
		for (PSSModel c : m_enum_children) {
			PSSInst inst = c.findStaticInst(id, run);
			if (inst != null)
				return inst;
		}
		return null;
	}

	/**
	 * Returns the static instance named id that this model declares itself: a static
	 * constant, or for an enum type one of its items; not an item of an enum it declares.
	 *
	 * @param id  the name
	 * @param run the run the lookup belongs to (see {@link #findStaticInst})
	 * @return the instance, or null
	 */
	PSSInst findOwnConst(String id, PSSRun run) {
		// the index keeps the first of each id, as a scan of m_static_insts in order would find
		if (m_static_index == null) {
			m_static_index = new HashMap<String, PSSInst>();
			for (PSSInst inst : m_static_insts)
				m_static_index.putIfAbsent(inst.getId(), inst);
		}
		PSSInst own = m_static_index.get(id);
		return own == null ? null : own.resolveStatic(run);
	}

	/**
	 * Returns the static constant or enum item named id that a qualified name {@code
	 * T::id} names: one this model declares. An import does not declare what it imports
	 * (PSS 3.1 Section 18.1.3), so it is not a member.
	 *
	 * @param id  the name
	 * @param run the run the lookup belongs to (see {@link #findStaticInst(String, PSSRun)})
	 * @return the instance, or null
	 */
	public PSSInst findMemberStatic(String id, PSSRun run) {
		return findOwnStaticInst(id, run);
	}

	/**
	 * Tells whether this namespace declares a member named id: a declaration, a static
	 * constant or a field, not one that it imports. An enum item is a member of its enum
	 * type, not of the namespace that declares the type (PSS 3.1 Section 7.5.1 g)).
	 *
	 * @param id the name, unqualified
	 * @return true if it does
	 */
	boolean declares(String id) {
		if (findMember(id) != null || declaresField(id))
			return true;
		for (PSSInst inst : m_static_insts)
			if (inst.getId().equals(id))
				return true;
		return false;
	}

	public void addComponentDataDecl(PSSComponentDataDeclModel data_decl) {
		PSSMessage.Fatal(getClass().getSimpleName() + "::addComponentDataDecl is not implemented");
	}

	public PSSFlowRefModel addFlowRef(PSSFlowRefModel node) {
		return null;
	}

	public PSSAttrField addAttrField(PSSAttrField node) {
		return null;
	}

	public PSSConstraint addConstraint(PSSConstraint node) {
		PSSMessage.Fatal(getClass().getSimpleName() + "::addConstraint is not implemented");
		return null;
	}

	public PSSConstraint addDefaultConstraint(PSSConstraint node) {
		PSSMessage.Fatal(getClass().getSimpleName() + "::addDefaultConstraint is not implemented");
		return null;
	}

	public void addExecBlock(PSSExecBlock block) {
		PSSMessage.Fatal(getClass().getSimpleName() + "::addExecBlock is not implemented");
	}

	public PSSConstraintList getConstraintList() {
		PSSMessage.Fatal(getClass().getSimpleName() + "::getConstraintList is not implemented");
		return null;
	}

	/**
	 * Declares a new instance of this model.
	 *
	 * @param id   name of the instance
	 * @param rand {@code true} if the instance can be randomized
	 */
	public PSSInst declInst(String id, boolean rand) {
		PSSMessage.Fatal(getClass().getSimpleName() + "::declInst is not implemented");
		return null;
	}

	/**
	 * Declares a new instance of this model for a run. Only a component needs the run
	 * while it is declared, for the initializers of its fields; the instance is not yet
	 * in the instance tree that leads to the run.
	 *
	 * @param id   name of the instance
	 * @param rand {@code true} if the instance can be randomized
	 * @param run  the run, or null
	 */
	public PSSInst declInst(String id, boolean rand, PSSRun run) {
		return declInst(id, rand);
	}

	/**
	 * Declares a new instance of this model. The instance and this model will have
	 * the same ID. This method simply invokes {@link #declInst(String, boolean)}.
	 *
	 * @param rand the instance can be randomized
	 */
	public PSSInst declInst(boolean rand) {
		return declInst(m_id, rand);
	}

	/**
	 * Declares a new instance of the model in the parent instance.
	 *
	 * @param parent_inst the parent instance
	 * @param id          name of the instance
	 * @param rand        {@code true} if the instance can be randomized
	 */
	public PSSInst declInst(PSSInst parent_inst, String id, boolean rand) {
		PSSInst inst = declInst(id, rand);
		parent_inst.addInst(inst);
		return inst;
	}

	public void declEnumItem(PSSInst inst) {
		;
	}

	public void declEnumInst(PSSInst inst) {
		for (int i = 0; i < children.size(); i++) {
			PSSModel child = children.get(i);

			child.declEnumItem(inst);
		}
		if (m_parent != null) {
			m_parent.declEnumInst(inst);
		}
	}

	public void init_up(PSSInst inst) {
		PSSMessage.Fatal(getClass().getSimpleName() + "::init_up is not implemented");
	}

	public void init_down(PSSInst inst) {
		PSSMessage.Fatal(getClass().getSimpleName() + "::init_down is not implemented");
	}

	public void evalActivity(PSSInst inst) {
		PSSMessage.Fatal(getClass().getSimpleName() + "::evalActivity is not implemented");
	}

	public void getTargetCode(PSSInst inst, PSSExecKind exec_kind) {
		PSSMessage.Fatal(getClass().getSimpleName() + "::getTargetCode is not implemented");
	}

	public PSSModel findObject(String hierarchy_id) {
		if (hierarchy_id.equals(m_hierarchy_id)) {
			return this;
		}

		for (int i = 0; i < children.size(); i++) {
			PSSModel node = children.get(i);
			node = node.findObject(hierarchy_id);
			if (node != null) {
				return node;
			}
		}

		return null;
	}

	/**
	 * Finds a declaration among the members of this model and the packages it imports
	 * into the lexical scope lex.
	 *
	 * @param hierarchy_id the name, possibly qualified by {@code ::}
	 * @param lex          the lexical scope the name is written in (see {@link #applies})
	 * @return the declaration, or null
	 */
	private PSSModel findDeclarationUnder(String hierarchy_id, PSSLexicalScope lex) {
		int scope = hierarchy_id.indexOf("::");
		if (scope < 0)
			return findFirstUnder(hierarchy_id, false, lex);
		PSSModel first = findFirstUnder(hierarchy_id.substring(0, scope), true, lex);
		return first == null ? null : first.findMember(hierarchy_id.substring(scope + 2));
	}

	/**
	 * Finds the declaration of a name, or of the first element of a qualified name,
	 * among the members of this model and the packages it imports into the lexical
	 * scope lex.
	 *
	 * @param id        the name, without {@code ::}
	 * @param namespace true for the first element of a qualified name, which only a
	 *                  package, a package alias or a type declares (PSS 3.1 Section 18.3)
	 * @param lex       the lexical scope the name is written in (see {@link #applies})
	 * @return the declaration, or null
	 */
	private PSSModel findFirstUnder(String id, boolean namespace, PSSLexicalScope lex) {
		// PSS 3.1 Section 18.3 c) 1), 2) i): the members of the scope come before a
		// package alias of the same name, which a later source unit may add.
		PSSModel alias = null;
		for (int i = 0; i < children.size(); i++) {
			PSSModel child = children.get(i);
			if (child.m_id.equals(id)) {
				if (child instanceof PSSImportStmtModel) {
					// An alias names its package once it is resolved, after the model is built.
					if (!((PSSImportStmtModel) child).resolved())
						continue;
					if (alias == null && applies((PSSImportStmtModel) child, lex))
						alias = child;
					continue;
				}
				if (!namespace || isNamespace(child))
					return child;
			}
		}
		if (alias != null)
			return alias;
		// PSS 3.1 Section 18.3 b): the members of the scope come before the members of
		// the packages it imports.
		PSSModel imported = null;
		for (PSSImportStmtModel child : m_import_children) {
			if (!applies(child, lex))
				continue;
			PSSModel node = child.findImported(id);
			boolean fits = node != null && (!namespace || isNamespace(node));
			if (child.isExplicit()) {
				if (fits)
					return node;
				// An explicit import of id hides the wildcard imports of id (PSS 3.1
				// Section 18.1.3), also when the member it names is of another kind.
				if (child.names(id))
					return null;
				continue;
			}
			// PSS 3.1 Section 18.1.3: a name declared in two wildcard-imported packages
			// is imported from neither; one package imported twice is one declaration.
			if (fits && imported != null && node != imported)
				return null;
			if (fits)
				imported = node;
		}
		return imported;
	}

	/** True for a declaration that a qualified name can access down from: a package or a type. */
	private static boolean isNamespace(PSSModel m) {
		return m instanceof PSSPackageModel || m instanceof PSSComponentModel
			|| m instanceof PSSActionModel || m instanceof PSSStructModel
			|| m instanceof PSSEnumModel;
	}

	/**
	 * Finds the declaration that a qualified name {@code T::hierarchy_id} names, where T
	 * is this model: a member of this model, and so on along the name. What a package
	 * imports is not its member (PSS 3.1 Section 18.1.3, Example 271).
	 *
	 * @param hierarchy_id the name after {@code T::}, possibly qualified by {@code ::}
	 * @return the declaration, or null
	 */
	public PSSModel findMember(String hierarchy_id) {
		int scope = hierarchy_id.indexOf("::");
		String id = scope < 0 ? hierarchy_id : hierarchy_id.substring(0, scope);
		for (PSSModel child : children) {
			if (!(child instanceof PSSImportStmtModel) && child.m_id.equals(id))
				return scope < 0 ? child : child.findMember(hierarchy_id.substring(scope + 2));
		}
		return null;
	}

	/**
	 * The text of the error for a type name written in this model that names no
	 * declaration. For a qualified name it tells the element that is missing: the first
	 * element resolves to the nearest package, package alias or type of its name, and
	 * each further one is a member of the namespace before it (PSS 3.1 Section 18.3).
	 *
	 * @param name the type name as written
	 * @param lex  the lexical scope the name is written in; null for that of this model
	 * @return the text, without the location
	 */
	public String typeNotDeclared(String name, PSSLexicalScope lex) {
		String text = "Cannot find type declaration '" + name + "'";
		String[] elems = name.split("::", -1);
		if (elems.length < 2 || elems[0].isEmpty())
			return text;
		PSSModel ns = findNamespace(elems[0], lex != null ? lex : lexical());
		if (ns == null)
			return text + ": '" + elems[0] + "' is not declared";
		String path = elems[0];
		for (int i = 1; i < elems.length; i++) {
			PSSModel next = ns.findMember(elems[i]);
			if (next == null)
				return text + ": '" + path + "' has no member '" + elems[i] + "'";
			path += "::" + elems[i];
			ns = next;
		}
		return text;
	}

	/**
	 * Finds the function an unqualified call names, from this scope outward. PSS 3.1
	 * Section 18.3 b), c): the members of each scope, then the packages it imports;
	 * a member of another kind with the same name (e.g. an action) is passed over.
	 *
	 * @param id the function name
	 * @return the function, or null
	 */
	public PSSFunctionModel findFunction(String id) {
		return findFunction(id, lexical());
	}

	/**
	 * Finds the function an unqualified call written in the lexical scope lex names, from
	 * this scope outward (see {@link #findFunction(String)}).
	 *
	 * @param id  the function name
	 * @param lex the lexical scope the call is written in (see {@link #applies})
	 * @return the function, or null
	 */
	public PSSFunctionModel findFunction(String id, PSSLexicalScope lex) {
		for (PSSModel child : children) {
			if (child instanceof PSSFunctionModel && child.m_id.equals(id))
				return (PSSFunctionModel) child;
		}
		PSSFunctionModel imported = null;
		for (PSSImportStmtModel child : m_import_children) {
			if (!applies(child, lex))
				continue;
			PSSModel node = child.findImported(id);
			if (child.isExplicit()) {
				if (node instanceof PSSFunctionModel)
					return (PSSFunctionModel) node;
				// An explicit import of id hides the wildcard imports of id (PSS 3.1
				// Section 18.1.3); a member of another kind is passed over, as a local one is.
				if (child.names(id))
					break;
				continue;
			}
			if (!(node instanceof PSSFunctionModel))
				continue;
			// PSS 3.1 Section 18.1.3: a function declared in two wildcard-imported packages
			// is imported from neither, and the search goes on outward (18.3 c)).
			if (imported != null && node != imported) {
				imported = null;
				break;
			}
			imported = (PSSFunctionModel) node;
		}
		if (imported != null)
			return imported;
		return m_parent == null ? null : m_parent.findFunction(id, lex);
	}

	/**
	 * Finds the declaration a name written in this model names, from this scope outward.
	 *
	 * Examples:
	 * - findDeclaration("action_a")
	 * - findDeclaration("component_c::action_a")
	 * - findDeclaration("package_p::component_c::action_a")
	 *
	 * @param hierarchy_id the name, possibly qualified by {@code ::}
	 * @return the declaration, or null
	 */
	public PSSModel findDeclaration(String hierarchy_id) {
		return findDeclaration(hierarchy_id, lexical());
	}

	/**
	 * Finds the declaration a name written in the lexical scope lex names, from this
	 * scope outward (see {@link #findDeclaration(String)}).
	 *
	 * @param hierarchy_id the name, possibly qualified by {@code ::}
	 * @param lex          the lexical scope the name is written in (see {@link #applies})
	 * @return the declaration, or null
	 */
	public PSSModel findDeclaration(String hierarchy_id, PSSLexicalScope lex) {
		int scope = hierarchy_id.indexOf("::");
		if (scope < 0) {
			for (PSSModel m = this; m != null; m = m.m_parent) {
				PSSModel res = m.findFirstUnder(hierarchy_id, false, lex);
				if (res != null)
					return res;
				if (m.m_parent == null && m.m_id.equals(hierarchy_id))
					return m;
			}
			return null;
		}
		// PSS 3.1 Section 18.3: the nearest declaration of the first element of a
		// qualified name is the one the rest of the name accesses down from, so a
		// declaration of the same name in an outer scope is not searched.
		String id = hierarchy_id.substring(0, scope);
		String rest = hierarchy_id.substring(scope + 2);
		if (id.isEmpty()) {
			// A leading :: names a member of the global namespace, which what an import
			// makes visible is not.
			PSSModel root = this;
			while (root.m_parent != null)
				root = root.m_parent;
			return root.findDeclarationUnder(rest, null);
		}
		for (PSSModel m = this; m != null; m = m.m_parent) {
			PSSModel first = m.findFirstUnder(id, true, lex);
			if (first != null)
				return first.findMember(rest);
			if (m.m_parent == null && m.m_id.equals(id))
				return m.findDeclarationUnder(rest, lex);
		}
		return null;
	}

	/**
	 * Finds the namespace that the qualifier of a qualified name in an expression, such
	 * as p in p::K or p::f(), names when written in the lexical scope lex of this model
	 * (PSS 3.1 Sections 18.1.3, 18.3): {@code ::} alone the global package; {@code ::a::b}
	 * a member a of the global package, which no import makes visible, then b of a;
	 * {@code a::b} the nearest package, package alias or type a from this scope outward,
	 * then b of a. A function, field or constant named a declares no namespace and does
	 * not hide one.
	 *
	 * @param q   the qualifier, without the trailing {@code ::}
	 * @param lex the lexical scope the name is written in (see {@link #applies})
	 * @return the namespace, or null
	 */
	public PSSModel findQualifier(String q, PSSLexicalScope lex) {
		PSSModel first;
		String rest;
		if (q.startsWith("::")) {
			PSSModel global = this;
			while (global.m_parent != null)
				global = global.m_parent;
			if (q.length() == 2)
				return global;
			int s = q.indexOf("::", 2);
			first = global.findFirstUnder(s < 0 ? q.substring(2) : q.substring(2, s), true, null);
			rest = s < 0 ? null : q.substring(s + 2);
		} else {
			int s = q.indexOf("::");
			first = findNamespace(s < 0 ? q : q.substring(0, s), lex);
			rest = s < 0 ? null : q.substring(s + 2);
		}
		return first == null || rest == null ? first : first.findMember(rest);
	}

	/**
	 * Finds the declaration of the first element of a qualified name written in the
	 * lexical scope lex, from this scope outward: the nearest package, package alias or
	 * type of that name (PSS 3.1 Section 18.3).
	 *
	 * @param id  the first element
	 * @param lex the lexical scope the name is written in (see {@link #applies})
	 * @return the declaration, or null
	 */
	PSSModel findNamespace(String id, PSSLexicalScope lex) {
		for (PSSModel m = this; m != null; m = m.m_parent) {
			PSSModel first = m.findFirstUnder(id, true, lex);
			if (first != null)
				return first;
			if (m.m_parent == null && m.m_id.equals(id))
				return m;
		}
		return null;
	}

	/**
	 * True for the global package and a package: several statements, in one source
	 * file or in several, declare their members, while an import applies in its own
	 * statement or file only (PSS 3.1 Section 18.1.3).
	 */
	private boolean mergesStatements() {
		return m_parent == null || this instanceof PSSPackageModel;
	}

	/**
	 * Records the lexical scope this declaration is written in. A declaration whose
	 * parent is the global package or a package records it, as that parent is declared
	 * by several lexical scopes.
	 *
	 * @param lex the package declaration statement or the global scope of the file
	 */
	public final void setLexical(PSSLexicalScope lex) {
		m_lexical = lex;
	}

	/**
	 * The lexical scope that the code written in this model is in: the package
	 * declaration statement or the global scope of the file around its declaration.
	 *
	 * @return the scope; null for the global package and a package, which several
	 *         lexical scopes declare, and for a declaration that records none
	 */
	public final PSSLexicalScope lexical() {
		if (mergesStatements())
			return null;
		return m_lexical != null ? m_lexical : m_parent.lexical();
	}

	/**
	 * Tells whether the import c, a child of this model, applies to a name written in
	 * the lexical scope lex (PSS 3.1 Section 18.1.3): an import of a component applies
	 * in the component; an import of the global package or of a package applies in the
	 * statement or file that holds it and in the scopes nested in that one, so it applies
	 * when that statement or file is lex or a scope around lex.
	 */
	private boolean applies(PSSImportStmtModel c, PSSLexicalScope lex) {
		if (!mergesStatements())
			return true;
		for (PSSLexicalScope s = lex; s != null; s = s.outer())
			if (s.owner() == this)
				return ((PSSModel) c).m_lexical == s;
		return false;
	}

	/**
	 * The action types, declared here or in a scope above, with an output of
	 * flow_data_type: the producers that can be inferred for an input of that type (PSS
	 * 3.1 Section 14.1 a)).
	 */
	public PSSInferredActionList getInferredAction(PSSModel flow_data_type) {
		PSSInferredActionList list = new PSSInferredActionList();
		for (int i = 0; i < children.size(); i++) {
			PSSModel child = children.get(i);
			PSSFlowRefModel ref = child.getFlowRef(true, flow_data_type);

			if (ref != null) {
				PSSInferredAction infa = new PSSInferredAction((PSSActionModel) child, ref);
				list.add(infa);
			}
		}
		if (m_parent != null) {
			PSSInferredActionList parent_list = m_parent.getInferredAction(flow_data_type);
			list.addAll(parent_list);
		}
		return list;
	}

	public PSSComponentModel getComp() {
		if (m_parent != null) {
			if (m_parent.getClass().getSimpleName().equals("PSSComponentModel")) {
				return (PSSComponentModel) m_parent;
			} else {
				return m_parent.getComp();
			}
		}
		return null;
	}

	public PSSModel findPackageDeclaration(String id) {
		for (int i = 0; i < children.size(); i++) {
			PSSModel child = children.get(i);
			if (child.m_id.equals(id)) {
				return child;
			}
		}
		if (m_parent == null)
			return null;
		else
			return m_parent.findPackageDeclaration(id);
	}

	public PSSFlowRefModel getFlowRef(boolean output, PSSModel flow_data_type) {
		return null;
	}

	/**
	 * Tells whether this type declares a field of this name, whether or not an instance
	 * of it holds the field yet.
	 *
	 * @param id the name of the field
	 * @return true if it does
	 */
	public boolean declaresField(String id) {
		return false;
	}

	public String getId() {
		return m_id;
	}

	/**
	 * Returns the exec kind of an exec block.
	 *
	 * @return the kind of the exec block this model is, or null for a model that is
	 *         not an exec block
	 */
	public PSSExecKind getExecKind() {
		return null;
	}

	public String getText() {
		PSSMessage.Fatal(getClass().getSimpleName() + "::getText is not implemented");
		return null;
	}

	public void dump(String indent) {
		for (int i = 0; i < children.size(); i++) {
			PSSModel node = children.get(i);
			node.dump(indent);
		}
	}

	public final ArrayList<PSSModel> getChildren() {
		return children;
	}

	public final PSSModel getParent() {
		return m_parent;
	}

	/**
	 * Records the access protection of the attribute id that this type declares.
	 *
	 * @param id     the attribute
	 * @param access its protection; null for public, which is not recorded
	 */
	public final void declareAccess(String id, PSSAccess access) {
		if (access == null)
			return;
		if (m_restricted == null)
			m_restricted = new HashMap<String, PSSAccess>();
		m_restricted.put(id, access);
	}

	/**
	 * The protection of the attribute id that this type declares, when code written in
	 * accessor may not access it (PSS 3.1 Section 17.4): accessor is neither this type
	 * nor a type nested in it.
	 *
	 * @param id       the attribute
	 * @param accessor the type or package the access is written in
	 * @return the protection that denies the access, or null when it is allowed
	 */
	public final PSSAccess deniedAccess(String id, PSSModel accessor) {
		PSSAccess access = m_restricted == null ? null : m_restricted.get(id);
		if (access == null)
			return null;
		for (PSSModel m = accessor; m != null; m = m.m_parent)
			if (m == this)
				return null;
		return access;
	}

	public final void setParent(PSSModel m_parent) {
		this.m_parent = m_parent;
	}

	public final String getHierarchyId() {
		return m_hierarchy_id;
	}

	/**
	 * The declared type of the field of this name that this type declares. For a data
	 * field it is the type as written, so a named type is not resolved; a field declared
	 * with array dimensions has an array type. A field of another kind has the type
	 * declaration it names (see PSSActionModel.fieldType: a flow object reference, comp).
	 * Nothing is evaluated.
	 *
	 * @param id the name of the field
	 * @return the type, or null when this type declares no field of this name
	 */
	public PSSModel fieldType(String id) {
		return null;
	}
}

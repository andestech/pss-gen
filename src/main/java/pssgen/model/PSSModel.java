package pssgen.model;

import java.util.*;

import pssgen.activity.PSSInferredAction;
import pssgen.activity.PSSInferredActionList;
import pssgen.inst.PSSInst;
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
	/** the enum and import-statement children, in declaration order */
	private final transient List<PSSModel> m_enum_children = new ArrayList<PSSModel>();
	private final transient List<PSSImportStmtModel> m_import_children = new ArrayList<PSSImportStmtModel>();

	/** the attributes this type declares private or protected (PSS 3.1 Section 17.4); null while all are public */
	private Map<String, PSSAccess> m_restricted;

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
		else if (node instanceof PSSImportStmtModel)
			m_import_children.add((PSSImportStmtModel) node);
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
	 * model, its enums and the packages it wildcard-imports.
	 *
	 * @param id  the name
	 * @param run the run the lookup belongs to, which a static constant is evaluated
	 *            for; null outside a run
	 * @return the instance, or null
	 */
	public PSSInst findStaticInst(String id, PSSRun run) {
		PSSInst own = findOwnStaticInst(id, run);
		if (own != null)
			return own;
		// the static constants and enum items of the packages this model imports, after
		// its own (PSS 3.1 Sections 18.3 b) 4) and c) 2); 18.1.3: a local declaration
		// takes precedence over a wildcard import; a name declared in two
		// wildcard-imported packages is imported from neither)
		PSSInst imported = null;
		for (PSSImportStmtModel c : m_import_children) {
			PSSInst inst = c.findImportedStatic(id, run);
			if (inst != null && imported != null && inst != imported)
				return null;
			if (inst != null)
				imported = inst;
		}
		return imported;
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
		// the index keeps the first of each id, as a scan of m_static_insts in order would find
		if (m_static_index == null) {
			m_static_index = new HashMap<String, PSSInst>();
			for (PSSInst inst : m_static_insts)
				m_static_index.putIfAbsent(inst.getId(), inst);
		}
		PSSInst own = m_static_index.get(id);
		if (own != null)
			return own.resolveStatic(run);
		for (PSSModel c : m_enum_children) {
			PSSInst inst = c.findStaticInst(id, run);
			if (inst != null)
				return inst;
		}
		return null;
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
	 * Finds a declaration under this model.
	 *
	 * @param hierarchy_id
	 * @return
	 */
	public PSSModel findDeclarationUnder(String hierarchy_id) {
		String id = hierarchy_id;
		String child_id = "";

		int scope = hierarchy_id.indexOf("::");
		if (scope >= 0) {
			id = hierarchy_id.substring(0, scope);
			child_id = hierarchy_id.substring(scope + 2);
		}
		// PSS 3.1 Section 18.3 c) 1), 2) i): the members of the scope come before a
		// package alias of the same name, which a later source unit may add.
		PSSModel alias = null;
		for (int i = 0; i < children.size(); i++) {
			PSSModel child = children.get(i);

			// Once an alias has matched, the search goes on for members only: an import
			// after it is not resolved, as it would not be if the alias were returned
			// at once.
			if (child instanceof PSSImportStmtModel && alias == null)
				((PSSImportStmtModel) child).findPackage();

			if (child.m_id.equals(id)) {
				if (child instanceof PSSImportStmtModel) {
					if (alias == null)
						alias = child;
					continue;
				}
				if (child_id.length() == 0) {
					return child;
				} else {
					return child.findDeclaration(child_id);
				}
			}
		}
		if (alias != null)
			return child_id.length() == 0 ? alias : alias.findDeclaration(child_id);
		// PSS 3.1 Section 18.3 b): the members of the scope come before the members of
		// the packages it imports.
		for (int i = 0; i < children.size(); i++) {
			PSSModel child = children.get(i);

			if (child.getClass().getSimpleName().equals("PSSImportStmtModel")) {
				PSSModel node = child.findDeclaration(id);
				if (node != null) {
					return node;
				}
			}
		}
		return null;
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
		for (PSSModel child : children) {
			if (child instanceof PSSFunctionModel && child.m_id.equals(id))
				return (PSSFunctionModel) child;
		}
		for (PSSModel child : children) {
			if (child instanceof PSSImportStmtModel) {
				PSSModel node = child.findDeclaration(id);
				if (node instanceof PSSFunctionModel)
					return (PSSFunctionModel) node;
			}
		}
		return m_parent == null ? null : m_parent.findFunction(id);
	}

	public PSSModel findDeclaration(String hierarchy_id) {
		/**
		 * @breif find the declaration of a mode from the current namespace
		 *
		 *        Examples:
		 *        - findDeclaration("action_a")
		 *        - findDeclaration("component_c::action_a")
		 *        - findDeclaration("package_p::component_c::action_a")
		 */
		PSSModel res = findDeclarationUnder(hierarchy_id);

		if (res != null)
			return res;

		if (m_parent == null) {
			int scope = hierarchy_id.indexOf("::");
			if (m_id.equals(scope < 0 ? hierarchy_id : hierarchy_id.substring(0, scope)))
				if (scope < 0)
					return this;
				else
					return findDeclarationUnder(hierarchy_id.substring(scope + 2));
			return null;
		} else
			return m_parent.findDeclaration(hierarchy_id);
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

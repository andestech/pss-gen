package pssgen.model;

import java.util.*;

import pssgen.inst.PSSInst;
import pssgen.util.PSSRun;

public class PSSImportStmtModel extends PSSModel {

	String m_type_id;

	/** true for a wildcard import {@code import p::*;} */
	private final boolean m_wildcard;

	/** the name x of an explicit import {@code import p::x;}, else "" */
	private final String m_member;

	/**
	 * Constructs an import statement.
	 *
	 * @param type_id  the name written after {@code import}, without {@code ::*}: the
	 *                 imported package, or {@code p::x} of an explicit import
	 * @param wildcard true for {@code import p::*;}
	 * @param alias    the name {@code pp} of {@code import p as pp;}, else ""; a qualified
	 *                 name {@code pp::x} finds this import, which searches the package
	 */
	public PSSImportStmtModel(String type_id, boolean wildcard, String alias) {
		super(alias);

		m_type_id = type_id;
		m_wildcard = wildcard;
		// PSS 3.1 Section 18.1.3: a qualified name without ::* or an alias imports its
		// last element from the package that the elements before it name.
		boolean explicit = !wildcard && alias.isEmpty() && type_id.replaceFirst("^::", "").contains("::");
		m_member = explicit ? type_id.substring(type_id.lastIndexOf("::") + 2) : "";
	}

	public void dump (String indent) {
		
		System.out.println(indent + "import " +  m_type_id);

	}
	/**
	 * Returns a static constant or an enum item named id that this import makes visible:
	 * one declared in the package of a wildcard import, or the static constant an
	 * explicit import of id names. Imports are not transitive (PSS 3.1 Section 18.1.3),
	 * so the package's own imports are not searched.
	 *
	 * @param id  the name
	 * @param run the run the lookup belongs to, which a static constant is evaluated
	 *            for; null outside a run
	 * @return the constant or item, or null
	 */
	public PSSInst findImportedStatic(String id, PSSRun run) {
		if (!imports(id))
			return null;
		return m_wildcard ? m_package.findOwnStaticInst(id, run) : m_package.findOwnConst(id, run);
	}

	/** True when this resolved explicit import imports the name id. */
	boolean names(String id) {
		return m_package != null && !m_member.isEmpty() && m_member.equals(id);
	}

	/** True when this import is resolved and makes the name id visible, if its package declares it. */
	private boolean imports(String id) {
		return m_package != null && m_wildcard || names(id);
	}

	/** True once the package of this import is fixed, in m_package (see #resolve). */
	private transient boolean m_resolved;

	private transient PSSModel m_package;

	/**
	 * Returns the imported package. An import takes effect once the model is built and
	 * the import is resolved (see PSSGenVisitor.checkImports): a package that a later
	 * statement or source unit declares is not there before.
	 *
	 * @return the package, or null
	 */
	public PSSModel findPackage() {
		return m_package;
	}

	/** Tells whether the package of this import is fixed (see #resolve). */
	boolean resolved() {
		return m_resolved;
	}

	/**
	 * Fixes the package of this import, once every source unit is read. Imports are
	 * resolved in the order they are written, so the name of this import sees the imports
	 * before it, not itself or those after it.
	 *
	 * @return the package, or null when the import names none
	 */
	public PSSModel resolve() {
		// PSS 3.1 Sections 18.1.3 and 18.3: the first element of the package name is the
		// nearest package, package alias or type of its name visible where the import is
		// written; each element after it is a member of the one before; a leading ::
		// starts at the global scope.
		String[] elems = getPackageId().split("::", -1);
		PSSModel decl;
		if (elems[0].isEmpty()) {
			decl = getParent();
			while (decl.getParent() != null)
				decl = decl.getParent();
		} else
			decl = getParent().findNamespace(elems[0], lexical());
		for (int i = 1; i < elems.length && decl != null; i++)
			decl = decl.findMember(elems[i]);
		if (decl instanceof PSSImportStmtModel)
			decl = ((PSSImportStmtModel) decl).findPackage();
		m_package = decl instanceof PSSPackageModel ? decl : null;
		m_resolved = true;
		return m_package;
	}

	/** True for an explicit import {@code import p::x;}: no wildcard, no alias, a qualified name. */
	public boolean isExplicit() {
		return !m_member.isEmpty();
	}

	/** The name of the imported package: {@code p} of an explicit import {@code import p::x;}. */
	public String getPackageId() {
		return isExplicit() ? m_type_id.substring(0, m_type_id.lastIndexOf("::")) : m_type_id;
	}

	/** The name x of an explicit import {@code import p::x;}, else "". */
	public String getMemberId() {
		return m_member;
	}

	/**
	 * Tells whether the package of this resolved explicit import declares the name it
	 * imports: a member or a static constant of the package. An enum item is a member of
	 * its enum type, not of the package (PSS 3.1 Section 7.5.1 g)).
	 */
	public boolean findsMember() {
		return m_package != null && m_package.declares(m_member);
	}

	/** Tells whether the namespace that holds this explicit import declares the name it imports. */
	public boolean scopeDeclaresMember() {
		return getParent().declares(m_member);
	}

	/**
	 * Returns the declaration named id that this import makes visible: a member of the
	 * package that this wildcard import imports, or the member an explicit import of id
	 * names; an alias or an import of the package name makes no member visible by its bare
	 * name. Imports are not transitive and a wildcard imports the content of that exact
	 * namespace (PSS 3.1 Section 18.1.3), so neither the package's own imports nor the
	 * namespaces around it are searched.
	 *
	 * @param id the name, unqualified
	 * @return the declaration, or null
	 */
	public PSSModel findImported(String id) {
		return imports(id) ? m_package.findMember(id) : null;
	}

	/** A qualified name {@code pp::x} names x in the package of the alias pp. */
	@Override
	public PSSModel findMember(String hierarchy_id) {
		PSSModel package_decl = findPackage();
		return package_decl == null ? null : package_decl.findMember(hierarchy_id);
	}

	/** A qualified name {@code pp::x} names x in the package of the alias pp. */
	@Override
	public PSSInst findMemberStatic(String id, PSSRun run) {
		PSSModel package_decl = findPackage();
		return package_decl == null ? null : package_decl.findMemberStatic(id, run);
	}
}

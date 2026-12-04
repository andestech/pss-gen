package pssgen.model;

import java.util.*;

import pssgen.inst.PSSInst;
import pssgen.util.PSSMessage;
import pssgen.util.PSSRun;

public class PSSImportStmtModel extends PSSModel {

	String m_type_id;

	/** true for a wildcard import {@code import p::*;} */
	private final boolean m_wildcard;

	/**
	 * Constructs an import statement.
	 *
	 * @param type_id  the imported package
	 * @param wildcard true for {@code import p::*;}
	 * @param alias    the name {@code pp} of {@code import p as pp;}, else ""; a qualified
	 *                 name {@code pp::x} finds this import, which searches the package
	 */
	public PSSImportStmtModel(String type_id, boolean wildcard, String alias) {
		super(alias);

		m_type_id = type_id;
		m_wildcard = wildcard;
	}

	public void dump (String indent) {
		
		System.out.println(indent + "import " +  m_type_id);

	}
	/**
	 * Returns a static constant or an enum item declared in the package that this
	 * wildcard import imports. Imports are not transitive (PSS 3.1 Section 18.1.3), so
	 * the package's own imports are not searched.
	 *
	 * @param id  the name
	 * @param run the run the lookup belongs to, which a static constant is evaluated
	 *            for; null outside a run
	 * @return the constant or item, or null
	 */
	public PSSInst findImportedStatic(String id, PSSRun run) {
		if (!m_wildcard)
			return null;
		PSSModel package_decl = getParent().findPackageDeclaration(m_type_id);
		if (!(package_decl instanceof PSSPackageModel))
			return null;
		return package_decl.findOwnStaticInst(id, run);
	}

	/**
	 * Returns the imported package.
	 *
	 * @return the package; an error when there is none
	 */
	public PSSModel findPackage() {
		PSSModel package_decl = getParent().findPackageDeclaration(m_type_id);

		if (package_decl == null) {
			PSSMessage.Error("IMPORT", "cannot not find package '" + m_type_id + "'");
		}
		return package_decl;
	}

	/**
	 * Returns the declaration named id that this import makes visible: a member of the
	 * package that this wildcard import imports; an alias or an import of the package
	 * name makes no member visible by its bare name. Imports are not transitive and a wildcard imports the content of
	 * that exact namespace (PSS 3.1 Section 18.1.3), so neither the package's own imports
	 * nor the namespaces around it are searched.
	 *
	 * @param id the name, unqualified
	 * @return the declaration, or null
	 */
	public PSSModel findImported(String id) {
		if (!m_wildcard)
			return null;
		PSSModel package_decl = findPackage();
		return package_decl == null ? null : package_decl.findMember(id);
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

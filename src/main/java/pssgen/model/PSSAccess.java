package pssgen.model;

/**
 * The access protection of a data attribute that is not public (PSS 3.1 Section 17.4).
 * A private attribute is accessible only from the element that declares it; a
 * protected one also from the elements that inherit from it and their extensions,
 * which PSSGen does not support (Sections 17.1, 17.2), so for now the two give the
 * same access. Code written in a type nested in the declaring element, such as an
 * action of a component, is within that element.
 */
public enum PSSAccess {
	PROTECTED("protected", "(c)", " and from the elements that inherit from it"),
	PRIVATE("private", "(b)", "");

	private final String m_keyword;
	private final String m_item;
	private final String m_also;

	PSSAccess(String keyword, String item, String also) {
		m_keyword = keyword;
		m_item = item;
		m_also = also;
	}

	/**
	 * @param keyword an access modifier as written: public, protected or private
	 * @return the access, or null for public, which is the default and is not recorded
	 */
	public static PSSAccess of(String keyword) {
		for (PSSAccess a : values())
			if (a.m_keyword.equals(keyword))
				return a;
		return null;
	}

	/** the ID of the error an access that this protection denies gives */
	public String rule() {
		return "PSS 3.1 Section 17.4 " + m_item;
	}

	/**
	 * The text of the error an access that this protection denies gives.
	 *
	 * @param path     the reference as written, up to the attribute
	 * @param id       the attribute
	 * @param owner    the type that declares it
	 * @param accessor the type or package the reference is written in
	 */
	public String message(String path, String id, PSSModel owner, PSSModel accessor) {
		return "'" + path + "' accesses the " + m_keyword + " attribute '" + id + "' of '" + owner.getHierarchyId()
				+ "' from " + describe(accessor) + "; a " + m_keyword + " attribute is accessible only from the"
				+ " element that declares it" + m_also;
	}

	private static String describe(PSSModel m) {
		String id = m.getHierarchyId();
		return id == null || id.isEmpty() ? "the global package" : "'" + id + "'";
	}
}

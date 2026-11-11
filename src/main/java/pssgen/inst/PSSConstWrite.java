package pssgen.inst;

import pssgen.util.PSSMessage;

/**
 * The errors for a write to a static constant. PSS 2.0 Section 21.1.1.1 b) calls the
 * field a static constant, and Section 22.7.3 lists what an assignment in an exec block
 * or a function may set, which a constant is not; Section 22.3.3 passes an aggregate
 * argument by handle, so a write through such a parameter writes the constant too.
 * Section 8.8.4 makes the use of a key a map does not hold illegal, which for a constant
 * map is always a mistake: no write can add the key later.
 */
public final class PSSConstWrite {

	private PSSConstWrite() {
	}

	/**
	 * Reports an assignment to a static constant, or to an element or a field of one.
	 *
	 * @param target the instance assigned
	 * @param text   the assignment as written, e.g. "K = 5"
	 * @param ctx    the instance where the assignment is evaluated
	 * @param first  the instance the first name of the assigned path names, or null
	 */
	public static void checkAssign(PSSInst target, String text, PSSInst ctx, PSSInst first) {
		String c = target.constOf();
		if (c == null)
			return;
		String what = target.isConstValue() ? "static const" : target.getParent() == null
			? "an element of static const" : "a field of static const";
		PSSMessage.Error("PSS 2.0 Section 22.7.3", "A static constant is never assigned: '" + text + "' writes " + what
			+ " '" + c + "'" + byHandle(first) + sameNameField(c, ctx));
	}

	/**
	 * Reports a call of a method that changes a static constant or a collection in one.
	 *
	 * @param target the instance the method is called on
	 * @param text   the call as written, e.g. "L.push_back(2)"
	 * @param ctx    the instance where the call is evaluated
	 * @param first  the instance the first name of the path names, or null
	 */
	public static void checkModify(PSSInst target, String text, PSSInst ctx, PSSInst first) {
		String c = target.constOf();
		if (c == null)
			return;
		PSSMessage.Error("PSS 2.0 Section 22.7.3", "A static constant is never modified: '" + text + "' modifies static const '"
			+ c + "'" + byHandle(first) + sameNameField(c, ctx));
	}

	/**
	 * Reports an element access with a key that a constant map does not hold.
	 *
	 * @param map  the map, a static constant or part of one
	 * @param text the access as written, e.g. "G[\"A\"]"
	 * @param ctx  the instance where the access is evaluated
	 */
	public static void missingKey(PSSInst map, String text, PSSInst ctx) {
		String c = map.constOf();
		PSSMessage.Error("PSS 2.0 Section 8.8.4", "A key that a map does not hold references no element: '" + text
			+ "' on static const '" + c + "'" + sameNameField(c, ctx));
	}

	/** ", passed to 'f' by handle (...)" when first is an aggregate parameter of a function. */
	private static String byHandle(PSSInst first) {
		if (!(first instanceof PSSRefInst) || !(first.getParent() instanceof PSSFunctionInst))
			return "";
		return ", passed to '" + first.getParent().getTypeModel().getId() + "' by handle (PSS 2.0 Section 22.3.3)";
	}

	/**
	 * "; the component field of the same name is 'pss_top.G'" when the root component of
	 * ctx has a field with the constant's simple name, which a model that keeps a
	 * constant and a component field of one name may have meant.
	 */
	private static String sameNameField(String const_name, PSSInst ctx) {
		String simple = const_name.substring(const_name.lastIndexOf(':') + 1);
		PSSInst top = ctx;
		while (top != null && top.getContainer() != null)
			top = top.getContainer();
		if (!(top instanceof PSSComponentInst))
			return "";
		PSSInst field = top.findChild(simple);
		if (field == null || field.constOf() != null)
			return "";
		return "; the component field of the same name is '" + top.getId() + "." + simple + "'";
	}
}

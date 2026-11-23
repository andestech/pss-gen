package pssgen.expr;

import java.math.BigInteger;
import java.util.function.Supplier;

import pssgen.inst.PSSActionInst;
import pssgen.inst.PSSArrayInst;
import pssgen.inst.PSSBoolInst;
import pssgen.inst.PSSComponentInst;
import pssgen.inst.PSSComponentRefInst;
import pssgen.inst.PSSFlowRefInst;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSIntInst;
import pssgen.inst.PSSListInst;
import pssgen.inst.PSSMapInst;
import pssgen.inst.PSSRefInst;
import pssgen.inst.PSSSetInst;
import pssgen.inst.PSSStaticConstInst;
import pssgen.inst.PSSStringInst;
import pssgen.inst.PSSStructInst;
import pssgen.model.PSSArrayModel;
import pssgen.model.PSSBoolModel;
import pssgen.model.PSSComponentModel;
import pssgen.model.PSSFunctionModel;
import pssgen.model.PSSFunctionReturnType;
import pssgen.model.PSSIntModel;
import pssgen.model.PSSListModel;
import pssgen.model.PSSMapModel;
import pssgen.model.PSSModel;
import pssgen.model.PSSRefModel;
import pssgen.model.PSSSetModel;
import pssgen.model.PSSStringModel;
import pssgen.util.PSSException;

/**
 * The declared types that the selfType of a path or call is taken from (PSS 3.1 Table
 * 21, "as declared"). Each rule is a closed list: a kind of instance, type or method
 * that is not on it has no declared type here (null), so the path is NONE.
 */
final class PSSDeclaredTypes {

	private PSSDeclaredTypes() {
	}

	/**
	 * Runs a lookup by name with the static constants unevaluated (see
	 * PSSStaticConstInst.unevaluated); an error raised by the lookup gives null.
	 */
	static PSSModel lookup(Supplier<PSSModel> body) {
		return PSSStaticConstInst.unevaluated(() -> {
			try {
				return body.get();
			} catch (PSSException e) {
				return null;
			}
		});
	}

	/**
	 * The declared type of the instance that the first name of a path names:
	 * <ul>
	 * <li>an int or bit field, local or parameter (exact class PSSIntInst, so that an
	 * enum and the index of a procedural repeat, which are subclasses, are not on the
	 * list): its width and signedness, which are those of its declaration; none for an
	 * instance that holds values as given, whose value need not be of its width and
	 * signedness;</li>
	 * <li>a bool field (exact class PSSBoolInst): bool;</li>
	 * <li>a static constant: its declared type;</li>
	 * <li>the field comp of an action: the component type of the action (PSS 3.1 Section
	 * 9.1.5);</li>
	 * <li>any other reference, a handle: the type it is declared to refer to;</li>
	 * <li>a flow object reference: the flow object type it is declared with;</li>
	 * <li>a struct, action, component, list, array, map, set or string instance: its
	 * type.</li>
	 * </ul>
	 * A reference is not followed to what it refers to.
	 *
	 * @param inst the instance, or null
	 * @return the type, or null for any other instance
	 */
	static PSSModel of(PSSInst inst) {
		if (inst == null)
			return null;
		if (inst.getClass() == PSSIntInst.class) {
			PSSIntInst i = (PSSIntInst) inst;
			return i.holdsValuesAsGiven() ? null : new PSSIntModel(i.getWidth(), i.isSigned());
		}
		if (inst.getClass() == PSSBoolInst.class)
			return PSSBoolModel.getInstance();
		if (inst instanceof PSSStaticConstInst)
			return ((PSSStaticConstInst) inst).declaredType();
		if (inst instanceof PSSComponentRefInst && inst.getParent() instanceof PSSActionInst) {
			PSSModel action = inst.getParent().getTypeDecl();
			PSSModel comp = action == null ? null : action.getParent();
			return comp instanceof PSSComponentModel ? comp : null;
		}
		if (inst instanceof PSSRefInst) {
			PSSRefModel ref = ((PSSRefInst) inst).getTypeModel();
			return ref == null ? null : ref.getPlainTypeModel();
		}
		if (inst instanceof PSSFlowRefInst)
			return inst.getTypeDecl();
		if (inst instanceof PSSStructInst || inst instanceof PSSActionInst || inst instanceof PSSComponentInst
				|| inst instanceof PSSListInst || inst instanceof PSSArrayInst || inst instanceof PSSMapInst
				|| inst instanceof PSSSetInst || inst instanceof PSSStringInst)
			return inst.getTypeModel();
		return null;
	}

	/**
	 * t with a named type resolved and a reference type taken as the type it refers to.
	 *
	 * @param t a type, or null
	 * @return the type, or null when a name does not resolve
	 */
	static PSSModel declared(PSSModel t) {
		t = PSSTyped.resolved(t);
		if (t instanceof PSSRefModel)
			t = PSSTyped.resolved(((PSSRefModel) t).getPlainTypeModel());
		return t;
	}

	/**
	 * The type of a subscript of a value of type t: the element type of a list or an
	 * array, the value type of a map, bit for an int or bit type (a bit-select, PSS 3.1
	 * Section 8.6.1); null for any other type.
	 */
	static PSSModel indexed(PSSModel t) {
		if (t instanceof PSSListModel)
			return ((PSSListModel) t).getElementTypeModel();
		if (t instanceof PSSArrayModel)
			return ((PSSArrayModel) t).getElementTypeModel();
		if (t instanceof PSSMapModel)
			return ((PSSMapModel) t).getValueType();
		if (t instanceof PSSIntModel)
			return new PSSIntModel(1, false);
		return null;
	}

	/** int, the result type of size(), sum(), find() and find_last() */
	private static PSSModel intModel() {
		return new PSSIntModel(PSSIntModel.DEFAULT_INT_SIZE, true);
	}

	/**
	 * The return type of the built-in method name of a value of type owner, by the
	 * signatures of PSS 3.1 Sections 7.6.3 and 7.9: size() of a list, array, set, map or
	 * string, sum() of an array of an integer type (Table 8), find() and find_last() of a
	 * string: int; pop_front() and pop_back() of a list, delete() of a list: the element
	 * type; delete() of a map: the value type. Any other method, and these of any other
	 * type, is null.
	 */
	static PSSModel builtin(PSSModel owner, String name) {
		switch (name) {
			case "size":
				return owner instanceof PSSListModel || owner instanceof PSSArrayModel || owner instanceof PSSSetModel
						|| owner instanceof PSSMapModel || owner instanceof PSSStringModel ? intModel() : null;
			case "sum":
				return owner instanceof PSSArrayModel
						&& declared(((PSSArrayModel) owner).getElementTypeModel()) instanceof PSSIntModel ? intModel() : null;
			case "find":
			case "find_last":
				return owner instanceof PSSStringModel ? intModel() : null;
			case "pop_front":
			case "pop_back":
				return owner instanceof PSSListModel ? ((PSSListModel) owner).getElementTypeModel() : null;
			case "delete":
				if (owner instanceof PSSListModel)
					return ((PSSListModel) owner).getElementTypeModel();
				return owner instanceof PSSMapModel ? ((PSSMapModel) owner).getValueType() : null;
			default:
				return null;
		}
	}

	/** The return type of the function m, null when m is no function or returns nothing. */
	static PSSModel returnType(PSSModel m) {
		if (!(m instanceof PSSFunctionModel))
			return null;
		PSSFunctionReturnType r = ((PSSFunctionModel) m).getPrototype().getReturnType();
		return r == null || r.isVoid() ? null : r.getDataType();
	}

	/**
	 * The type of a part-select x[msb:lsb] of a path of type path (PSS 3.1 Section 8.6.1):
	 * bit[msb-lsb+1]. Only bounds built of literals and operators (PSSLiterals.only),
	 * whose evaluation reads no instance, are evaluated, each as a self-determined
	 * expression. NONE for any other bound, a negative lsb, msb below lsb, an msb that is
	 * not below the bit size of the path (an out-of-bounds bit index, which Section 8.6.1
	 * makes illegal) and an error in a bound, and for a path of any type other than an
	 * integer type. So the size is never above that of the path.
	 */
	static PSSExprType partSelect(PSSExprType path, PSSExpression msb, PSSExpression lsb, PSSInst scope) {
		if (!path.isInt() || !PSSLiterals.only(msb) || !PSSLiterals.only(lsb))
			return PSSExprType.NONE;
		try {
			BigInteger m = PSSTyped.value(msb, scope).toBigInteger();
			BigInteger l = PSSTyped.value(lsb, scope).toBigInteger();
			if (l.signum() < 0 || m.compareTo(l) < 0 || m.compareTo(BigInteger.valueOf(path.width())) >= 0)
				return PSSExprType.NONE;
			return PSSExprType.of(m.subtract(l).intValue() + 1, false);
		} catch (PSSException e) {
			return PSSExprType.NONE;
		}
	}
}

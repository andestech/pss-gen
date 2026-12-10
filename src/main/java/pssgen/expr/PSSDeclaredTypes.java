package pssgen.expr;

import java.math.BigInteger;
import java.util.function.Supplier;

import pssgen.inst.PSSActionInst;
import pssgen.inst.PSSArrayInst;
import pssgen.inst.PSSBoolInst;
import pssgen.inst.PSSComponentInst;
import pssgen.inst.PSSComponentRefInst;
import pssgen.inst.PSSEnumInst;
import pssgen.inst.PSSEnumItemInst;
import pssgen.inst.PSSFlowRefInst;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSIntInst;
import pssgen.inst.PSSListInst;
import pssgen.inst.PSSMapInst;
import pssgen.inst.PSSNamespaceInst;
import pssgen.inst.PSSEntityRefInst;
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
import pssgen.model.PSSEntityRefModel;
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
	 * <li>an int or bit field, local or parameter, and the index of a procedural repeat
	 * (see PSSIntInst.hasDeclaredType, which an enum, a subclass, is not on): its width and
	 * signedness, which are those of its declaration; none for an instance that holds
	 * values as given, whose value need not be of its width and signedness;</li>
	 * <li>a bool field (exact class PSSBoolInst): bool;</li>
	 * <li>a static constant: its declared type;</li>
	 * <li>the field comp of an action: the component type of the action (PSS 3.1 Section
	 * 9.1.5);</li>
	 * <li>any other reference, a handle: the type it is declared to refer to, or none
	 * where its referent need not hold values of that type (see referred);</li>
	 * <li>a flow object reference: the flow object type it is declared with;</li>
	 * <li>a struct, action, component or string instance: its type;</li>
	 * <li>a list, array, map or set instance: its type; none for one whose type holds an
	 * integer (see holdsInteger) and that holds values as given.</li>
	 * </ul>
	 *
	 * @param inst the instance, or null
	 * @return the type, or null for any other instance
	 */
	static PSSModel of(PSSInst inst) {
		if (inst == null)
			return null;
		if (inst instanceof PSSIntInst) {
			PSSIntInst i = (PSSIntInst) inst;
			return i.hasDeclaredType() ? new PSSIntModel(i.getWidth(), i.isSigned()) : null;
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
		if (inst instanceof PSSEntityRefInst)
			return ((PSSEntityRefInst) inst).getTypeModel().entityType();
		if (inst instanceof PSSRefInst) {
			PSSRefModel ref = ((PSSRefInst) inst).getTypeModel();
			return ref == null ? null
					: referred(ref.getPlainTypeModel(), ((PSSRefInst) inst).referenceOrNull());
		}
		if (inst instanceof PSSFlowRefInst)
			return inst.getTypeDecl();
		if (inst instanceof PSSStructInst || inst instanceof PSSActionInst || inst instanceof PSSComponentInst
				|| inst instanceof PSSStringInst)
			return inst.getTypeModel();
		if (inst instanceof PSSListInst || inst instanceof PSSArrayInst
				|| inst instanceof PSSMapInst || inst instanceof PSSSetInst)
			return inst.holdsValuesAsGiven() && holdsInteger(inst.getTypeModel()) ? null
					: inst.getTypeModel();
		return null;
	}

	/**
	 * The type the instance that the first name of a path names gives another operand as
	 * its expected type (PSS 3.1 Section 8.4.3): the enum type of a foreach iterator or
	 * index that stands for an enum value (PSSNamespaceInst.setEnumVariable); else the enum
	 * type of an enum field or of an enum item; else of(inst); else, for a list, array, map
	 * or set, its type, and for any other reference, the type it is declared to refer to.
	 * of() leaves out these last types where the values held need not be of their integer
	 * types; an expected type only gives a bare name an enum type to be found in (Section
	 * 18.3 a)) and converts no value, so they are declared types here. The closed list of
	 * of() is not widened, so the type of an expression under Table 21 does not change.
	 *
	 * @param inst the instance, or null
	 * @return the type, or null
	 */
	static PSSModel expected(PSSInst inst) {
		PSSModel variable = inst != null && inst.getParent() instanceof PSSNamespaceInst
				? ((PSSNamespaceInst) inst.getParent()).enumVariable(inst.getId()) : null;
		if (variable != null)
			return variable;
		if (inst instanceof PSSEnumInst)
			return ((PSSEnumInst) inst).enumType();
		if (inst instanceof PSSEnumItemInst)
			return ((PSSEnumItemInst) inst).enumType();
		PSSModel t = of(inst);
		if (t != null)
			return t;
		if (inst instanceof PSSListInst || inst instanceof PSSArrayInst
				|| inst instanceof PSSMapInst || inst instanceof PSSSetInst)
			return inst.getTypeModel();
		if (inst instanceof PSSRefInst && !(inst instanceof PSSComponentRefInst)) {
			PSSRefModel ref = ((PSSRefInst) inst).getTypeModel();
			return ref == null ? null : ref.getPlainTypeModel();
		}
		return null;
	}

	/**
	 * The type of a reference declared to refer to a value of type declared, that refers
	 * to r. A reference of an aggregate type is passed a handle to the instance of the
	 * caller, with no conversion of its elements (PSS 3.1 Section 20.3.2), or holds a
	 * temporary that holds values as given (see PSSRefInst.assign), so the value read
	 * through it need not be of the declared type. That type is the type of the reference
	 * when r is null (it refers to nothing yet) or declared holds no integer (see
	 * holdsInteger), where no conversion of an integer is at stake; else when r, as far as
	 * reading it shows, holds values of that type: r does not hold values as given and
	 * the integer types in the type of r are those of declared (see sameIntegers). For
	 * any other r the reference has no type, so the expression that reads it is evaluated
	 * as eval evaluates it. Nothing is evaluated or created.
	 *
	 * @param declared the type the reference is declared to refer to
	 * @param r        the instance it refers to, or null
	 * @return the type, or null
	 */
	private static PSSModel referred(PSSModel declared, PSSInst r) {
		while (r instanceof PSSRefInst)
			r = ((PSSRefInst) r).referenceOrNull();
		if (r == null || !holdsInteger(declared))
			return declared;
		return !r.holdsValuesAsGiven() && sameIntegers(declared, r.getTypeModel()) ? declared
				: null;
	}

	/**
	 * True when t is an integer type, or a list, array or set type whose element type, or
	 * a map type whose key or value type, holds an integer, at any depth. A struct type is
	 * not looked into: a handle to a struct is of its type (PSSStructModel.isCompatible).
	 */
	static boolean holdsInteger(PSSModel t) {
		t = declared(t);
		if (t instanceof PSSIntModel)
			return true;
		if (t instanceof PSSListModel || t instanceof PSSArrayModel || t instanceof PSSSetModel)
			return holdsInteger(PSSTyped.elementType(t));
		if (t instanceof PSSMapModel)
			return holdsInteger(((PSSMapModel) t).getKeyType())
					|| holdsInteger(((PSSMapModel) t).getValueType());
		return false;
	}

	/**
	 * True when a and b have the same integer types at each depth: two integer types of
	 * one width and signedness; two list or array types, in either order, whose element
	 * types are the same so; two set types so; two map types whose key types and whose
	 * value types are the same so; two types neither of which is an integer, list, array,
	 * set or map type. Array sizes are not compared, and a named size is not evaluated.
	 * False for any other pair, and when a type does not resolve.
	 */
	static boolean sameIntegers(PSSModel a, PSSModel b) {
		a = declared(a);
		b = declared(b);
		if (a == null || b == null)
			return false;
		if (a instanceof PSSIntModel || b instanceof PSSIntModel)
			return a instanceof PSSIntModel && b instanceof PSSIntModel
					&& ((PSSIntModel) a).getSize() == ((PSSIntModel) b).getSize()
					&& ((PSSIntModel) a).isSigned() == ((PSSIntModel) b).isSigned();
		boolean a_seq = a instanceof PSSListModel || a instanceof PSSArrayModel;
		boolean b_seq = b instanceof PSSListModel || b instanceof PSSArrayModel;
		if (a_seq || b_seq || a instanceof PSSSetModel || b instanceof PSSSetModel)
			return (a_seq ? b_seq : a instanceof PSSSetModel && b instanceof PSSSetModel)
					&& sameIntegers(PSSTyped.elementType(a), PSSTyped.elementType(b));
		if (a instanceof PSSMapModel || b instanceof PSSMapModel)
			return a instanceof PSSMapModel && b instanceof PSSMapModel
					&& sameIntegers(((PSSMapModel) a).getKeyType(), ((PSSMapModel) b).getKeyType())
					&& sameIntegers(((PSSMapModel) a).getValueType(),
							((PSSMapModel) b).getValueType());
		return true;
	}

	/**
	 * t with a named type resolved and a reference type taken as the type it refers to.
	 *
	 * @param t a type, or null
	 * @return the type, or null when a name does not resolve
	 */
	static PSSModel declared(PSSModel t) {
		t = PSSTyped.resolved(t);
		if (t instanceof PSSEntityRefModel)
			return ((PSSEntityRefModel) t).entityType();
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
		return new PSSIntModel(PSSIntModel.INT_SIZE, true);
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

	/**
	 * The return type of the built-in method name of a value of type owner that returns a
	 * collection, by the signatures of PSS 3.1 Section 7.9: to_list() of an array or set,
	 * a list of its elements; to_set() of an array or list, a set of its elements; keys()
	 * and values() of a map, a set of its keys and a list of its values. Null for any other
	 * method or type. It gives an expected type only (PSSExpected): builtin keeps the
	 * methods whose result Table 21 types.
	 */
	static PSSModel collection(PSSModel owner, String name) {
		PSSModel elem = owner instanceof PSSArrayModel ? ((PSSArrayModel) owner).getElementTypeModel()
				: owner instanceof PSSListModel ? ((PSSListModel) owner).getElementTypeModel()
				: owner instanceof PSSSetModel ? ((PSSSetModel) owner).getElementTypeModel() : null;
		switch (name) {
			case "to_list":
				return elem != null && !(owner instanceof PSSListModel) ? new PSSListModel(elem) : null;
			case "to_set":
				return elem != null && !(owner instanceof PSSSetModel) ? new PSSSetModel(elem) : null;
			case "keys":
				return owner instanceof PSSMapModel ? new PSSSetModel(((PSSMapModel) owner).getKeyType()) : null;
			case "values":
				return owner instanceof PSSMapModel ? new PSSListModel(((PSSMapModel) owner).getValueType()) : null;
			default:
				return null;
		}
	}

	/**
	 * The type of parameter i of the built-in method name of a value of type owner, called
	 * with n arguments, by the signatures of PSS 3.1 Sections 7.9.3 to 7.9.5: of a list,
	 * insert(int index, data_type element), delete(int index), push_front(data_type
	 * element) and push_back(data_type element), data_type being the element type; of a
	 * set, insert and delete of an element; of a map, insert(key, value) and delete(key),
	 * with the key and value types. Null for any other method, parameter or type, and for
	 * a count of arguments the method does not take.
	 */
	static PSSModel parameter(PSSModel owner, String name, int i, int n) {
		if (owner instanceof PSSListModel) {
			PSSModel elem = ((PSSListModel) owner).getElementTypeModel();
			switch (name) {
				case "insert":
					return n != 2 ? null : i == 0 ? intModel() : elem;
				case "delete":
					return n == 1 ? intModel() : null;
				case "push_front":
				case "push_back":
					return n == 1 ? elem : null;
				default:
					return null;
			}
		}
		if (owner instanceof PSSSetModel)
			return (name.equals("insert") || name.equals("delete")) && n == 1
					? ((PSSSetModel) owner).getElementTypeModel() : null;
		if (owner instanceof PSSMapModel) {
			PSSMapModel map = (PSSMapModel) owner;
			if (name.equals("insert") && n == 2)
				return i == 0 ? map.getKeyType() : map.getValueType();
			return name.equals("delete") && n == 1 ? map.getKeyType() : null;
		}
		return null;
	}

	/**
	 * True when the bound b of a part-select, a constant expression (PSS 3.1 Sections
	 * 8.6.1 and 8.2), is built of the literals and operators PSSLiterals.only lists and of
	 * plain paths (no part-select, index or call) that each name a static constant (see
	 * namesConstant). Evaluating such a bound reads no field. A path in a null scope is
	 * not resolved.
	 */
	static boolean constantBound(PSSExpression b, PSSInst scope) {
		return PSSLiterals.only(b, e -> scope != null && namesConstant(e, scope));
	}

	/**
	 * True when e is a plain path that names a static constant: one that resolves,
	 * creating nothing, to the value of a constant, or to the declaration of a constant
	 * that has no value yet in the run. Reading the second gives it its value: the
	 * initializer of a constant is a constant expression, which calls pure functions only
	 * (PSS 3.1 Section 8.2), and its value does not depend on where or when it is first
	 * read (see PSSStaticConstInst). A constant without a value is not one inside a
	 * resolution that creates nothing (PSSPathReads.resolve) or a lookup of declarations
	 * (PSSStaticConstInst.unevaluated), where it cannot take its value.
	 */
	private static boolean namesConstant(PSSExpression e, PSSInst scope) {
		if (!plainPath(e))
			return false;
		java.util.List<PSSInst> insts = PSSPathReads.resolve((PSSRefPathExpression) e, scope);
		if (insts != null)
			return insts.size() == 1 && insts.get(0) != null && insts.get(0).constOf() != null;
		if (PSSPathReads.resolving() || PSSStaticConstInst.unevaluated())
			return false;
		java.util.List<PSSInst> decl = PSSStaticConstInst
				.unevaluated(() -> PSSPathReads.resolve((PSSRefPathExpression) e, scope));
		return decl != null && decl.size() == 1 && decl.get(0) instanceof PSSStaticConstInst;
	}

	/**
	 * True when the bound b of a part-select is built of the literals and operators
	 * PSSLiterals.only lists and of plain paths (see plainPath), to a field or to a static
	 * constant alike: the bound itself holds no call and no index. Reading a static
	 * constant that has no value yet runs its initializer, which may call a function.
	 */
	static boolean plainBound(PSSExpression b) {
		return PSSLiterals.only(b, PSSDeclaredTypes::plainPath);
	}

	/** True when e is a path without a part-select, an index or a call. */
	private static boolean plainPath(PSSExpression e) {
		if (e.getClass() != PSSRefPathExpression.class)
			return false;
		PSSRefPathExpression p = (PSSRefPathExpression) e;
		return p.getBitSliceFrom() == null && p.getRefPath() != null
				&& p.getRefPath().isPlainPath();
	}

	/**
	 * The type of a call of the function m, its return type; null when m is no function
	 * or returns nothing. Null too for a return type that is a list, array, map or set
	 * type that holds an integer (see holdsInteger): the result is held by a reference,
	 * which the call binds to a handle that need not be of the declared element types or
	 * to a temporary that may hold values as given (see referred), and the instance it
	 * refers to is not known before the call. So a path from such a call has no type, size() and
	 * sum() on it included.
	 */
	static PSSModel returnType(PSSModel m) {
		if (!(m instanceof PSSFunctionModel))
			return null;
		PSSFunctionReturnType r = ((PSSFunctionModel) m).getPrototype().getReturnType();
		if (r == null || r.isVoid())
			return null;
		PSSModel t = declared(r.getDataType());
		boolean collection = t instanceof PSSListModel || t instanceof PSSArrayModel
				|| t instanceof PSSMapModel || t instanceof PSSSetModel;
		return collection && holdsInteger(t) ? null : r.getDataType();
	}

	/**
	 * The type a call of the function m gives another operand as its expected type: its
	 * declared return type, also a collection type that holds an integer, which returnType
	 * leaves out (see expected).
	 *
	 * @param m a function, or null
	 * @return the type, or null when m is no function or returns nothing
	 */
	static PSSModel expectedReturnType(PSSModel m) {
		if (!(m instanceof PSSFunctionModel))
			return null;
		PSSFunctionReturnType r = ((PSSFunctionModel) m).getPrototype().getReturnType();
		return r == null || r.isVoid() ? null : r.getDataType();
	}

	/**
	 * The type of a part-select x[msb:lsb] of a path of type path (PSS 3.1 Section 8.6.1):
	 * bit[msb-lsb+1]. Only bounds built of literals, operators and static constants are
	 * evaluated (see constantBound), each as a self-determined expression. NONE for any
	 * other bound, a negative lsb, msb below lsb, an msb that is not below the bit size of
	 * the path (an out-of-bounds bit index, which Section 8.6.1 makes illegal) and an
	 * error in a bound, and for a path of any type other than an integer type. So the size
	 * is never above that of the path.
	 */
	static PSSExprType partSelect(PSSExprType path, PSSExpression msb, PSSExpression lsb, PSSInst scope) {
		if (!path.isInt())
			return PSSExprType.NONE;
		try {
			if (!constantBound(msb, scope) || !constantBound(lsb, scope))
				return PSSExprType.NONE;
			return part(path, PSSTyped.value(msb, scope).toBigInteger(),
					PSSTyped.value(lsb, scope).toBigInteger());
		} catch (PSSException e) {
			return PSSExprType.NONE;
		}
	}

	/**
	 * The type of a part-select x[msb:lsb] of a path of type path as the target of an
	 * assignment (PSS 3.1 Table 23, Section 8.6.1), from the values msb and lsb of its
	 * bounds: bit[msb-lsb+1]; NONE where partSelect gives NONE for these values.
	 */
	static PSSExprType partSelectTarget(PSSExprType path, int msb, int lsb) {
		return part(path, BigInteger.valueOf(msb), BigInteger.valueOf(lsb));
	}

	/**
	 * bit[m-l+1] for the part-select x[m:l] of a path of type path; NONE for a path of any
	 * type other than an integer type, a negative l, m below l and an m that is not below
	 * the bit size of the path.
	 */
	private static PSSExprType part(PSSExprType path, BigInteger m, BigInteger l) {
		if (!path.isInt() || l.signum() < 0 || m.compareTo(l) < 0
				|| m.compareTo(BigInteger.valueOf(path.width())) >= 0)
			return PSSExprType.NONE;
		return PSSExprType.of(m.subtract(l).intValue() + 1, false);
	}
}

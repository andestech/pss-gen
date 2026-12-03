package pssgen.model;

import java.util.List;
import java.util.ArrayList;
import java.util.stream.Collectors;

import pssgen.expr.PSSExpression;
import pssgen.expr.PSSTyped;
import pssgen.inst.PSSInst;
import pssgen.util.PSSMessage;
import pssgen.value.PSSVal;

/**
 * This is a class for function prototypes.
 */
public class PSSFunctionPrototype {

    /** the function return type */
    PSSFunctionReturnType m_return_type;

    /** the function name */
    String m_id;

    /** the function parameters */
    List<PSSFunctionParameter> m_params;

    /** whether a parameter has the const qualifier (PSS 3.1 Section 20.2.3) */
    boolean m_has_const;

    /**
     * Constructs a function prototype with a return type, a function name, and a
     * list of function parameters.
     *
     * @param return_type the function return type
     * @param id          the function name
     * @param params      the function parameters
     */
    public PSSFunctionPrototype(PSSFunctionReturnType return_type, String id, List<PSSFunctionParameter> params) {
        m_return_type = return_type;
        m_id = id;
        m_params = params;

        // Check PSS 3.1 Section 20.2.4 (b)
        if (params != null) {
            boolean has_default = false;
            for (PSSFunctionParameter param : params) {
                m_has_const |= param.isConst();
                if (param.getDefaultValue() != null)
                    has_default = true;
                else if (has_default)
                    PSSMessage.Error("PSS 3.1 Section 20.2.4 (b)",
                            "In a function declaration, following a parameter with a specified default value, all subsequent parameters must also have default values specified.");
            }
        }
    }

    /**
     * Constructs a function prototype with a function name and a list of function
     * parameters. The function return type is {@link PSSReturnType#VOID}.
     *
     * @param id
     * @param params
     */
    public PSSFunctionPrototype(String id, List<PSSFunctionParameter> params) {
        this(PSSFunctionReturnType.VOID, id, params);
    }

    /**
     * Constructs a function prototype with a return type and a function name. The
     * function parameters is empty.
     *
     * @param return_type the function return type
     * @param id          the function name
     */
    public PSSFunctionPrototype(PSSFunctionReturnType return_type, String id) {
        this(return_type, id, new ArrayList<PSSFunctionParameter>());
    }

    /**
     * Constructs a function prototype with a function name. The function return
     * type is {@link PSSReturnType#VOID}. The function parameters is empty.
     *
     * @param id the function name
     */
    public PSSFunctionPrototype(String id) {
        this(PSSFunctionReturnType.VOID, id, new ArrayList<PSSFunctionParameter>());
    }

    /**
     * Returns the function return type.
     *
     * @return the function return type
     */
    public PSSFunctionReturnType getReturnType() {
        return m_return_type;
    }

    /**
     * Returns the function name.
     *
     * @return the function name
     */
    public String getID() {
        return m_id;
    }

    /**
     * Shadows a function of this prototype using a redeclared function of a
     * specified prototype.
     *
     * @param p the prototype of the redeclared function
     */
    public void redeclare(PSSFunctionPrototype p) {
        if (!getReturnType().equals(p.getReturnType())) {
            PSSMessage.Error("PSS 3.1 Section 20.2",
                    "The function declaration in the derived component must have the same return type as that in the base component.");
        }
        if (getParameters().size() != p.getParameters().size()) {
            PSSMessage.Error("PSS 3.1 Section 20.2",
                    "The function declaration in the derived component must have the same arguments as that in the base component.");
        }
        checkConst(p);
        for (int i = 0; i < getParameters().size(); i++) {
            PSSFunctionParameter param = getParameters().get(i);
            PSSFunctionParameter param_re = p.getParameters().get(i);
            if (!param.getDataType().equals(param_re.getDataType())) {
                PSSMessage.Error("PSS 3.1 Section 20.2",
                        "The function declaration in the derived component must have the same arguments as that in the base component.");
            }
        }
        checkDefaults(p);
    }

    /**
     * Checks the const qualifiers of p, a redeclaration of this function: const is part
     * of the function signature and appears in every declaration of the function (PSS
     * 3.1 Section 20.2.3 c)). Parameters are compared by position.
     *
     * @param p the prototype of the redeclared function
     */
    public void checkConst(PSSFunctionPrototype p) {
        for (int i = 0; i < getParameters().size() && i < p.getParameters().size(); i++) {
            PSSFunctionParameter param = getParameters().get(i);
            PSSFunctionParameter param_re = p.getParameters().get(i);
            if (param.isConst() && !param_re.isConst())
                PSSMessage.Error("PSS 3.1 Section 20.2.3 (c)", "The redeclaration of function '" + m_id
                        + "' declares parameter '" + param_re.getID()
                        + "' without the const qualifier, which the original declaration gives it; const is part of the function signature");
            if (!param.isConst() && param_re.isConst())
                PSSMessage.Error("PSS 3.1 Section 20.2.3 (c)", "The redeclaration of function '" + m_id
                        + "' declares parameter '" + param_re.getID()
                        + "' const, and the original declaration does not; const is part of the function signature");
        }
    }

    /** @return whether a parameter of this function has the const qualifier (PSS 3.1 Section 20.2.3) */
    public boolean hasConstParameter() {
        return m_has_const;
    }

    /**
     * Checks the default parameter values of p, a redeclaration of this function (PSS 3.1
     * Section 20.2.4 c)): p may give a default value only for a parameter that has one
     * here, and that value shall be equal to the one given here, which stays in effect.
     * Each default is evaluated as the source of an assignment to the type of its
     * parameter (Section 8.7.2, Table 23), and the two values are compared as that gives
     * them, before a store converts them to that type: with bit[8], 256 and 0 differ. Only
     * two defaults whose text differs are compared. Two that this can evaluate are compared
     * here, whether or not a call uses them; where one holds a path or a call (a named
     * constant, an enum item, a function call), only a call can evaluate it, so the two are
     * recorded with both parameters and compared by checkDefault at each call that uses
     * them, and not when no call uses them.
     *
     * @param p the prototype of the redeclared function
     */
    public void checkDefaults(PSSFunctionPrototype p) {
        for (int i = 0; i < getParameters().size() && i < p.getParameters().size(); i++) {
            PSSFunctionParameter param = getParameters().get(i);
            PSSFunctionParameter param_re = p.getParameters().get(i);
            PSSExpression def = param.getDefaultValue();
            PSSExpression def_re = param_re.getDefaultValue();
            if (def_re == null)
                continue;
            if (def == null)
                PSSMessage.Error("PSS 3.1 Section 20.2.4 (c)",
                        redeclaredDefault(param_re.getID()) + " may only be specified when a previous declaration specifies one");
            if (def.getText().equals(def_re.getText()))
                continue;
            PSSVal val;
            PSSVal val_re;
            try {
                val = PSSTyped.assign(def, null, param.getDataType());
                val_re = PSSTyped.assign(def_re, null, param_re.getDataType());
            } catch (RuntimeException e) {
                param.addOtherDefault(def_re);
                param_re.addOtherDefault(def);
                continue;
            }
            if (!val.equals(val_re))
                PSSMessage.Error("PSS 3.1 Section 20.2.4 (c)", redeclaredDefault(param_re.getID()) + " shall be equal to the original one");
        }
    }

    /**
     * Checks val, the default value of the parameter param of this function that the
     * invocation var uses, against the default values that the other declarations
     * of the function give param with a text that differs from that of the default the
     * call uses, where one of the two holds a path or a call (PSS 3.1 Section 20.2.4 c)).
     * Each default is evaluated as the source of an assignment to the type of param
     * (Section 8.7.2, Table 23), and the values are compared before a store converts them
     * to that type, as checkDefaults compares them.
     *
     * @param param a parameter of this function
     * @param val   the value of the default value of param as the source of an assignment
     *              to its type, before the store
     * @param var   the invocation of this function, in which a default is evaluated
     */
    public void checkDefault(PSSFunctionParameter param, PSSVal val, PSSInst var) {
        for (PSSExpression other : param.getOtherDefaults()) {
            if (!val.equals(PSSTyped.assign(other, var, param.getDataType())))
                PSSMessage.Error("PSS 3.1 Section 20.2.4 (c)", redeclaredDefault(param.getID()) + " shall be equal to the original one");
        }
    }

    /** The subject of the messages on the default value of parameter param in a redeclaration. */
    private String redeclaredDefault(String param) {
        return "The default value of parameter '" + param + "' in the redeclaration of function '" + m_id + "'";
    }

    /**
     * Returns the function parameters.
     *
     * @return the function parameters
     */
    public List<PSSFunctionParameter> getParameters() {
        return m_params;
    }

    @Override
    public boolean equals(Object obj) {
        if (obj instanceof PSSFunctionPrototype) {
            PSSFunctionPrototype p = (PSSFunctionPrototype) obj;
            return m_return_type.equals(p.m_return_type) && m_id.equals(p.m_id)
                    && m_params.equals(p.m_params);
        }
        return false;
    }

    @Override
    public String toString() {
        return m_return_type.toString() + " " + m_id + "("
                + String.join(", ", m_params.stream().map(p -> p.toString()).collect(Collectors.toList())) + ")";
    }

}

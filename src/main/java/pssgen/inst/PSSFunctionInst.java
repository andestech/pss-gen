package pssgen.inst;

import java.util.List;
import java.util.ArrayList;
import java.util.stream.Collectors;

import pssgen.expr.PSSExpression;
import pssgen.model.PSSDataTypeModel;
import pssgen.model.PSSExecKind;
import pssgen.model.PSSFunctionModel;
import pssgen.model.PSSFunctionParameter;
import pssgen.model.PSSFunctionReturnType;
import pssgen.model.PSSModel;
import pssgen.model.PSSEntityRefModel;
import pssgen.model.PSSRefModel;
import pssgen.model.PSSTypeCategory;
import pssgen.proc.PSSBreakException;
import pssgen.proc.PSSContinueException;
import pssgen.proc.PSSProcStmt;
import pssgen.proc.PSSReturnException;
import pssgen.util.PSSMessage;
import pssgen.value.PSSRefVal;
import pssgen.util.PSSRun;
import pssgen.value.PSSVal;

/**
 * A {@code PSSFunctionInst} is an invocation of a function.
 */
public class PSSFunctionInst extends PSSInst implements PSSIScope {

    /** the actual parameters */
    List<PSSVal> m_actuals;

    /** the formal parameters */
    List<PSSInst> m_formals;

    /** the returned value */
    PSSInst m_res;

    /** the location of the call, as "file:line:col: ", or empty */
    private String m_where = "";

    /** the actual parameters as written at the call; empty when not recorded */
    private List<PSSExpression> m_args = new ArrayList<PSSExpression>();

    /** the parameter whose default value is being evaluated, or null */
    private PSSFunctionParameter m_default_of;

    /**
     * the optional exec kind of the block containing the invocation of this
     * function
     */
    PSSExecKind m_kind;

    private static PSSModel resolve(PSSModel m) {
        // A struct or an enum may be a PSSDataTypeModel
        if (m instanceof PSSDataTypeModel) {
            m = ((PSSDataTypeModel) m).declared();
        }

        if (m instanceof PSSIAggregate)
            m = new PSSRefModel(m);

        return m;
    }

    /**
     * Constructs a function invocation.
     *
     * @param m       the function definition
     * @param actuals the actual parameters
     */
    public PSSFunctionInst(PSSFunctionModel m, List<PSSVal> actuals) {
        super(m.getPrototype().getID(), m.getPrototype().toString(), m, false);
        List<PSSFunctionParameter> params = m.getPrototype().getParameters();
        m_actuals = actuals;
        m_formals = new ArrayList<PSSInst>();
        for (int i = 0; i < params.size(); i++) {
            PSSFunctionParameter param = params.get(i);
            PSSVal actual = i < m_actuals.size() ? m_actuals.get(i) : null;

            // PSS 3.1 Section 20.3.2
            // Parameters of aggregate data types are passed as a handle to the instance in
            // the caller. Updates to these parameters in the callee will modify the
            // instances in the caller.
            if (param.isPlainDataType()) {
                PSSModel dt = resolve(param.getDataType());
                m_formals.add(dt.declInst(this, param.getID(), false));
            } else if (param.isRef()) {
                PSSTypeCategory t = param.getTypeCategory();
                PSSInst pi = new PSSRefModel(t).declInst(this, param.getID(), false);
                m_formals.add(pi);
            } else if (param.isType()) {
                if (actual == null)
                    PSSMessage.Error("PSSFunctionInst", "A value is required for the parameter " + param.getID());
                PSSInst pi = actual.getTypeModel().declInst(this, param.getID(), false);
                pi.holdValuesAsGiven();
                m_formals.add(pi);
            } else if (param.isStruct()) {
                if (actual == null)
                    PSSMessage.Error("PSSFunctionInst", "A value is required for the parameter " + param.getID());
                PSSInst pi = new PSSRefModel(PSSTypeCategory.STRUCT).declInst(this, param.getID(), false);
                m_formals.add(pi);
            } else {
                PSSMessage.Fatal("Unsupported type of function parameter: " + param.toString());
            }
        }
        PSSFunctionReturnType rt = m.getPrototype().getReturnType();
        if (rt.isVoid())
            m_res = null;
        else {
            PSSModel dr = resolve(rt.getDataType());
            m_res = dr.declInst("<" + m.getPrototype().getID() + ":return>", false);
            m_res.setOwner(this);
        }
    }

    /**
     * Records the location of the call, which the messages about its parameters and its
     * returned value start with.
     *
     * @param where the location as "file:line:col: ", or empty
     */
    public void setWhere(String where) {
        m_where = where == null ? "" : where;
    }

    /**
     * Returns the location of the call, as "file:line:col: ", or empty.
     *
     * @return the location of the call
     */
    public String where() {
        return m_where;
    }

    /**
     * Records the actual parameters as written at the call, which the messages about
     * the parameters name.
     *
     * @param args the actual parameters, in order
     */
    public void setArguments(List<PSSExpression> args) {
        m_args = args;
    }

    /**
     * True when param is of a reference type: ref action or ref component, not a struct,
     * or a component reference type ref C.
     */
    private static boolean isReference(PSSFunctionParameter param) {
        if (param.isPlainDataType() && param.getDataType() instanceof PSSEntityRefModel)
            return true;
        return param.isRef() && param.getTypeCategory() != PSSTypeCategory.STRUCT;
    }

    /** @return whether i is the instance that holds the value of this call */
    public boolean isResult(PSSInst i) {
        return i != null && i == m_res;
    }

    /**
     * Returns the actual parameter of formal as written at the call.
     *
     * @param formal a formal parameter of this invocation
     * @return the text, or null when the call gives formal no actual parameter or its
     *         text is not recorded
     */
    public String argumentText(PSSInst formal) {
        int i = -1;
        for (int j = 0; j < m_formals.size(); j++)
            if (m_formals.get(j) == formal)
                i = j;
        return i < 0 || i >= m_args.size() ? null : PSSExpression.writtenText(m_args.get(i));
    }

    /**
     * Returns the call as written, with the actual parameters as written at the call when
     * they are known, else with their values.
     *
     * @return the call text, e.g. "f(h, mk())"
     */
    public String callText() {
        if (m_args.size() != m_actuals.size())
            return toString();
        return ((PSSFunctionModel) super.getTypeModel()).getPrototype().getID() + "("
                + String.join(", ", m_args.stream().map(PSSExpression::writtenText).collect(Collectors.toList())) + ")";
    }

    /**
     * Returns the name of the called function.
     *
     * @return the name
     */
    public String name() {
        return ((PSSFunctionModel) super.getTypeModel()).getPrototype().getID();
    }

    /**
     * Returns the instance that holds the returned value, or null for a void function.
     *
     * @return the result instance
     */
    public PSSInst getResultInst() {
        return m_res;
    }

    /**
     * Sets the exec kind of this function invocation.
     *
     * @param kind an exec kind
     */
    public void setExecKind(PSSExecKind kind) {
        m_kind = kind;
    }

    /**
     * Returns the exec kind of this function invocation.
     *
     * @return the exec kind of this function invocation
     */
    public PSSExecKind getExecKind() {
        return m_kind;
    }

    /**
     * PSS 3.1 Section 20.2.4 a): a default parameter value is a constant expression, and
     * Section 18.3 resolves a name in it in the scope that declares the function. The
     * parameters are the children of this invocation, in which the default is
     * evaluated, so they are no children while it is.
     */
    @Override
    protected PSSInst findChild(String id) {
        PSSInst child = super.findChild(id);
        return m_default_of != null && isFormal(child) ? null : child;
    }

    /**
     * Returns the parameter with the const qualifier whose instance in this invocation
     * is inst, or null when inst is no such instance (PSS 3.1 Section 20.2.3).
     *
     * @param inst an instance
     * @return the const parameter, or null
     */
    public PSSFunctionParameter constParameter(PSSInst inst) {
        List<PSSFunctionParameter> params = ((PSSFunctionModel) super.getTypeModel()).getPrototype().getParameters();
        for (int j = 0; j < m_formals.size() && j < params.size(); j++)
            if (m_formals.get(j) == inst)
                return params.get(j).isConst() ? params.get(j) : null;
        return null;
    }

    /** @return whether a parameter of the called function has the const qualifier */
    public boolean hasConstParameter() {
        return ((PSSFunctionModel) super.getTypeModel()).getPrototype().hasConstParameter();
    }

    /** @return whether inst is the instance of a formal parameter of this invocation */
    public boolean isFormal(PSSInst inst) {
        for (PSSInst formal : m_formals)
            if (formal == inst)
                return true;
        return false;
    }

    /**
     * Returns the message for the name id that a default parameter value of this
     * function uses and that is not defined, or null when no default is being evaluated.
     *
     * @param id the name, a single token
     * @return the message, which starts with the location of the call
     */
    public String undefinedInDefault(String id) {
        if (m_default_of == null)
            return null;
        String subject = m_where + "The default value of parameter '" + m_default_of.getID() + "' of function '"
                + name() + "' ";
        if (isFormal(super.findChild(id)))
            return subject + "reads the parameter '" + id + "'; a default parameter value is a constant expression"
                    + " (PSS 3.1 Section 20.2.4 a))";
        return subject + "names '" + id + "', which is not defined where the function is declared; a name in a"
                + " default parameter value is resolved in the scope that declares the function";
    }

    /**
     * Evaluates this function invocation.
     *
     * @return the returned value
     */
    public PSSInst eval() {
        PSSFunctionModel m = (PSSFunctionModel) super.getTypeModel();
        List<PSSFunctionParameter> params = m.getPrototype().getParameters();
        List<PSSProcStmt> stmts = m.getStatements();

        if (stmts == null)
            PSSMessage.Fatal("Invocation of an external function is not implemented yet");

        if (params.size() > 0 && params.get(params.size() - 1).isVarargs())
            PSSMessage.Error("PSS 3.1 Section 20.2.5",
                    "PSS does not provide a native mechanism to operate on an unspecified number of parameters or on parameters with no declared type, nor does PSS define mapping of functions with generic/varargs parameters to foreign languages.");

        if (m_actuals.size() > params.size())
            PSSMessage.Error("", "Too many actual parameters passed to function " + m.getPrototype().getID());

        // The call is the site of the stores into the parameters and of the returned
        // value; each statement of the body is the site of its own evaluation.
        PSSRun site = runOrNull();
        if (site != null && site.warnsIntOverflow())
            site.enterSite(m_where);
        else
            site = null;
        try {
            // Assign actual parameters
            for (int i = 0; i < m_actuals.size(); i++) {
                if (PSSRefVal.isNull(m_actuals.get(i)) && !isReference(params.get(i)))
                    PSSMessage.Error("PSS 3.1 Section 20.3.2", where() + "null is given to parameter '"
                            + params.get(i).getID() + "' of '" + callText() + "', which is not of a reference "
                            + "type; null is given only to a parameter of a reference type, such as ref component");
                m_formals.get(i).assign(m_actuals.get(i));
            }

            for (int i = m_actuals.size(); i < m_formals.size(); i++) {
                PSSExpression def = params.get(i).getDefaultValue();
                if (def == null)
                    PSSMessage.Error("", "Formal parameter " + params.get(i).getID() + " is not initialized.");
                // The default is the source of an assignment to the type of the formal (Table
                // 23). The check of PSS 3.1 Section 20.2.4 c) compares that value, so the
                // default is evaluated once for both. PSS 3.1 Section 18.3: a name in the
                // default is resolved where the function is declared, as a name in its
                // body is, and not where the call is written.
                PSSVal val;
                m_default_of = params.get(i);
                try {
                    val = pssgen.expr.PSSTyped.assign(def, this, params.get(i).getDataType());
                    if (!params.get(i).getOtherDefaults().isEmpty())
                        m.getPrototype().checkDefault(params.get(i), val, this);
                } finally {
                    m_default_of = null;
                }
                m_formals.get(i).assign(val);
            }

            // Evaluate function body
            try {
                for (PSSProcStmt stmt : stmts) {
                    stmt.evalLocated(this);
                }
            } catch (PSSReturnException e) {
                if (m_res != null)
                    m_res.assign(e.getReturnValue());
            } catch (PSSBreakException e) {
                PSSProcStmt.outsideLoop("break", e.getWhere());
            } catch (PSSContinueException e) {
                PSSProcStmt.outsideLoop("continue", e.getWhere());
            }
        } catch (StackOverflowError e) {
            // PSSGenMain reports the innermost call that the stack of the Java VM ends in;
            // the call is open from the evaluation of its default parameter values on
            PSSRun run = runOrNull();
            if (run != null)
                run.stackRanOut(this, true);
            throw e;
        } finally {
            if (site != null)
                site.leaveSite();
        }

        return m_res;
    }

    /**
     * Returns the declared return type of the function, or null for a void function.
     *
     * @return the return type
     */
    public PSSModel getReturnType() {
        PSSFunctionReturnType rt = ((PSSFunctionModel) super.getTypeModel()).getPrototype()
                .getReturnType();
        return rt.isVoid() ? null : rt.getDataType();
    }

    @Override
    public String toString() {
        return ((PSSFunctionModel) super.getTypeModel()).getPrototype().getID() + "("
                + String.join(", ", m_actuals.stream().map(a -> a.getText()).collect(Collectors.toList())) + ")";
    }

}

package j2s;

import minijava.MiniJavaParser;
import minijava.syntaxtree.*;
import minijava.ParseException;
import minijava.visitor.GJVoidDepthFirst;
import minijava.visitor.GJDepthFirst;
import java.util.*;

public class J2S {
    public static void main(String[] args) {
        try {
            Goal root = new MiniJavaParser(System.in).Goal();

            ClassVisitor cv = new ClassVisitor();
            root.accept(cv, null);
            cv.processExtendedClass();

            SymbolTable st = new SymbolTable(cv.getClassTable());

            TypeVisitor tv = new TypeVisitor();
            SparrowStruct out = root.accept(tv, st);

            for (String line : out.first) {
                System.out.println(line);
            }
        } catch (ParseException e) {
            System.err.println("Parse error: " + e);
            System.exit(1);
        } catch (Exception e) {
            System.err.println("Compilation error: " + e);
            System.exit(1);
        }
    }
}

class TypeStruct {
    public String type;
    public boolean classType = false;

    public TypeStruct(String name) {
        type = name;
    }

    public TypeStruct(String name, boolean isClass) {
        type = name;
        classType = isClass;
    }
}

class SparrowStruct {
    public ArrayList<String> first = new ArrayList<>();
    public String second = "";
    public String rawClassName = "";
    public ArrayList<ArrayList<String>> optionalList = new ArrayList<>();
    public ArrayList<String> optionalResult = new ArrayList<>();
}

class MethodStruct {
    public TypeStruct returnType;
    private List<String> parameters = new ArrayList<>();
    public Map<String,TypeStruct> localVariables = new LinkedHashMap<>();

    public MethodStruct(TypeStruct type) {
        returnType = type;
    }

    public TypeStruct getReturnType() {
        return returnType;
    }

    public List<String> getParameters() {
        return parameters;
    }

    public Map<String,TypeStruct> getLocalVariables() {
        return localVariables;
    }
}

class ClassStruct {
    public String className;
    public String parent = null;
    public Map<String,TypeStruct> fields = new LinkedHashMap<>();
    public Map<String,MethodStruct> methods = new LinkedHashMap<>();
    private boolean visitingMethod = false;
    private String currentMethod;
    public HashSet<String> parentMethods = new HashSet<>();
    public int methodIndex = 0;
    public Map<String,Integer> methodPos = new LinkedHashMap<>();
    public int fieldIndex = 1;
    public Map<String,Integer> fieldPos = new LinkedHashMap<>();

    public ClassStruct(String name) {
        className = name;
    }

    public void markMethod(String name) {
        methodPos.put(name, methodIndex++);
    }

    public void markField(String name) {
        fieldPos.put(name, fieldIndex++);
    }

    public String getClassName() {
        return className;
    }

    public Map<String,TypeStruct> getFields() {
        return fields;
    }

    public Map<String,MethodStruct> getMethods() {
        return methods;
    }

    public String getParent() {
        return parent;
    }

    public boolean getVisitingMethod() {
        return visitingMethod;
    }

    public void setVisitingMethod(boolean b) {
        visitingMethod = b;
    }

    public String getCurrentMethod() {
        return currentMethod;
    }

    public void setCurrentMethod(String m) {
        currentMethod = m;
    }

    public void setParent(String p) {
        if (parent == null) {
            parent = p;
        }
    }
}

class SymbolTable {
    private Map<String,ClassStruct> classTable;

    public SymbolTable(Map<String,ClassStruct> table) {
        classTable = table;
    }

    public ClassStruct getClass(String name) {
        return classTable.get(name);
    }
}

class ClassVisitor extends GJVoidDepthFirst<ClassStruct> {
    private Map<String,ClassStruct> classTable = new LinkedHashMap<>();

    public Map<String,ClassStruct> getClassTable() {
        return classTable;
    }

    public void visit(MainClass n, ClassStruct argu) {
        String name = n.f1.f0.toString();
        ClassStruct cls = new ClassStruct(name);
        classTable.put(name, cls);

        MethodStruct main = new MethodStruct(new TypeStruct("void"));
        cls.getMethods().put("main", main);
        cls.markMethod("main");

        String argName = n.f11.f0.toString();
        main.getParameters().add(argName);
        main.getLocalVariables().put(argName, new TypeStruct("array"));

        cls.setVisitingMethod(true);
        cls.setCurrentMethod("main");
        n.f14.accept(this, cls);
        cls.setVisitingMethod(false);
        cls.setCurrentMethod(null);
    }

    public void visit(ClassDeclaration n, ClassStruct argu) {
        String name = n.f1.f0.toString();
        ClassStruct cls = new ClassStruct(name);
        classTable.put(name, cls);
        n.f3.accept(this, cls);
        n.f4.accept(this, cls);
    }

    public void visit(ClassExtendsDeclaration n, ClassStruct argu) {
        String name = n.f1.f0.toString();
        String parentName = n.f3.f0.toString();
        ClassStruct cls = new ClassStruct(name);
        cls.setParent(parentName);
        classTable.put(name, cls);
        n.f5.accept(this, cls);
        n.f6.accept(this, cls);
    }

    public void visit(VarDeclaration n, ClassStruct cls) {
        TypeStruct type = typeFromChoice(n.f0.f0);
        String id = n.f1.f0.toString();

        if (!cls.getVisitingMethod()) {
            cls.getFields().put(id, type);
            cls.markField(id);
        } else {
            cls.getMethods().get(cls.getCurrentMethod()).getLocalVariables().put(id, type);
        }
    }

    public void visit(MethodDeclaration n, ClassStruct cls) {
        TypeStruct ret = typeFromChoice(n.f1.f0);
        String name = n.f2.f0.toString();
        MethodStruct m = new MethodStruct(ret);
        cls.getMethods().put(name, m);
        cls.markMethod(name);
        cls.setVisitingMethod(true);
        cls.setCurrentMethod(name);
        n.f4.accept(this, cls);
        n.f7.accept(this, cls);
        cls.setVisitingMethod(false);
        cls.setCurrentMethod(null);
    }

    public void visit(FormalParameter n, ClassStruct cls) {
        TypeStruct type = typeFromChoice(n.f0.f0);
        String id = n.f1.f0.toString();
        MethodStruct m = cls.getMethods().get(cls.getCurrentMethod());
        m.getParameters().add(id);
        m.getLocalVariables().put(id, type);
    }

    private TypeStruct typeFromChoice(NodeChoice nc) {
        if (nc.which == 0) {
            return new TypeStruct("array");
        } else if (nc.which == 1) {
            return new TypeStruct("boolean");
        } else if (nc.which == 2) {
            return new TypeStruct("int");
        }

        return new TypeStruct(((Identifier) nc.choice).f0.toString(), true);
    }

    public void processExtendedClass() {
        List<String> order = topoSort();

        for (String name : order) {
            ClassStruct curClass = classTable.get(name);
            String parentName = curClass.getParent();

            if (parentName == null || !classTable.containsKey(parentName)) {
                continue;
            }

            ClassStruct parent = classTable.get(parentName);

            for (Map.Entry<String,Integer> entry : parent.methodPos.entrySet()) {
                String methodName = entry.getKey();

                if (!curClass.getMethods().containsKey(methodName)) {
                    curClass.getMethods().put(methodName, parent.getMethods().get(methodName));
                    curClass.parentMethods.add(methodName);
                }

                curClass.methodPos.put(methodName, entry.getValue());
            }

            int nextMethod = parent.methodPos.size();

            for (String methodName : curClass.methods.keySet()) {
                if (!parent.methods.containsKey(methodName)) {
                    curClass.methodPos.put(methodName, nextMethod++);
                }
            }

            List<String> ownFields = new ArrayList<>(curClass.fields.keySet());
            curClass.fieldPos.clear();

            for (Map.Entry<String,Integer> entry : parent.fieldPos.entrySet()) {
                String fName = entry.getKey();

                if (!curClass.getFields().containsKey(fName)) {
                    curClass.getFields().put(fName, parent.getFields().get(fName));
                    curClass.fieldPos.put(fName, entry.getValue());
                }
            }

            int nextField = 1;

            for (Integer pos : parent.fieldPos.values()) {
                if (pos >= nextField) {
                    nextField = pos + 1;
                }
            }

            for (String fName : ownFields) {
                curClass.fieldPos.put(fName, nextField++);
            }
        }
    }

    private List<String> topoSort() {
        List<String> result = new ArrayList<>();
        Set<String> visited = new HashSet<>();

        for (String name : classTable.keySet()) {
            if (!visited.contains(name)) {
                topoVisit(name, visited, result);
            }
        }

        return result;
    }

    private void topoVisit(String name, Set<String> visited, List<String> result) {
        visited.add(name);
        ClassStruct curClass = classTable.get(name);
        String parent = curClass.getParent();

        if (parent != null && classTable.containsKey(parent) && !visited.contains(parent)) {
            topoVisit(parent, visited, result);
        }

        result.add(name);
    }
}

class TypeVisitor extends GJDepthFirst<SparrowStruct, SymbolTable> {
    private static final Set<String> RESERVED_REGS;
    
    static {
        Set<String> s = new HashSet<>();
        s.add("a2"); 
        s.add("a3"); 
        s.add("a4"); 
        s.add("a5"); 
        s.add("a6"); 
        s.add("a7");
        s.add("s1"); 
        s.add("s2"); 
        s.add("s3"); 
        s.add("s4"); 
        s.add("s5"); 
        s.add("s6");
        s.add("s7"); 
        s.add("s8"); 
        s.add("s9"); 
        s.add("s10"); 
        s.add("s11");
        s.add("t0"); 
        s.add("t1"); 
        s.add("t2"); 
        s.add("t3"); 
        s.add("t4"); 
        s.add("t5");
        RESERVED_REGS = s;
    }

    private int counter = 0;
    private ClassStruct currentClass = null;
    private MethodStruct currentMethod = null;

    private String fresh() {
        return "v" + counter++;
    }

    private String mangle(String id) {
        return RESERVED_REGS.contains(id) ? "_" + id : id;
    }

    public SparrowStruct visit(Goal n, SymbolTable st) {
        SparrowStruct r = new SparrowStruct();
        SparrowStruct main = n.f0.accept(this, st);
        r.first.addAll(main.first);
        SparrowStruct rest = n.f1.accept(this, st);

        for (ArrayList<String> code : rest.optionalList) {
            r.first.addAll(code);
        }

        return r;
    }

    public SparrowStruct visit(MainClass n, SymbolTable st) {
        SparrowStruct r = new SparrowStruct();
        String cn = n.f1.f0.toString();
        ClassStruct cls = st.getClass(cn);

        r.first.add("func " + cn + "main()");

        currentClass = cls;
        currentMethod = cls.getMethods().get("main");

        SparrowStruct stmts = n.f15.accept(this, st);

        for (ArrayList<String> code : stmts.optionalList) {
            r.first.addAll(code);
        }

        String retVar = fresh();
        r.first.add(retVar + " = 0");
        r.first.add("return " + retVar);

        currentClass = null;
        currentMethod = null;
        return r;
    }

    public SparrowStruct visit(TypeDeclaration n, SymbolTable st) {
        return n.f0.choice.accept(this, st);
    }

    public SparrowStruct visit(ClassDeclaration n, SymbolTable st) {
        SparrowStruct r = new SparrowStruct();
        currentClass = st.getClass(n.f1.f0.toString());
        SparrowStruct methods = n.f4.accept(this, st);

        for (ArrayList<String> code : methods.optionalList) {
            r.first.addAll(code);
        }

        currentClass = null;
        return r;
    }

    public SparrowStruct visit(ClassExtendsDeclaration n, SymbolTable st) {
        SparrowStruct r = new SparrowStruct();
        currentClass = st.getClass(n.f1.f0.toString());
        SparrowStruct methods = n.f6.accept(this, st);

        for (ArrayList<String> code : methods.optionalList) {
            r.first.addAll(code);
        }

        currentClass = null;
        return r;
    }

    public SparrowStruct visit(MethodDeclaration n, SymbolTable st) {
        SparrowStruct r = new SparrowStruct();
        String mName = n.f2.f0.toString();
        MethodStruct m = currentClass.getMethods().get(mName);

        StringBuilder hdr = new StringBuilder("func " + currentClass.getClassName() + mName + "(this");

        for (String p : m.getParameters()) {
            hdr.append(" ").append(mangle(p));
        }

        hdr.append(")");
        r.first.add(hdr.toString());

        currentMethod = m;

        SparrowStruct stmts = n.f8.accept(this, st);

        for (ArrayList<String> code : stmts.optionalList) {
            r.first.addAll(code);
        }

        SparrowStruct retExpr = n.f10.accept(this, st);
        r.first.addAll(retExpr.first);
        r.first.add("return " + retExpr.second);

        currentMethod = null;
        return r;
    }

    public SparrowStruct visit(Statement n, SymbolTable st) {
        return n.f0.choice.accept(this, st);
    }

    public SparrowStruct visit(Block n, SymbolTable st) {
        SparrowStruct r = new SparrowStruct();
        SparrowStruct stmts = n.f1.accept(this, st);

        for (ArrayList<String> code : stmts.optionalList) {
            r.first.addAll(code);
        }

        return r;
    }

    public SparrowStruct visit(AssignmentStatement n, SymbolTable st) {
        SparrowStruct r = new SparrowStruct();
        String id = n.f0.f0.toString();
        SparrowStruct rhs = n.f2.accept(this, st);
        r.first.addAll(rhs.first);

        if (isLocalVar(id)) {
            r.first.add(mangle(id) + " = " + rhs.second);
        } else if (isField(id)) {
            int pos = currentClass.fieldPos.get(id);
            r.first.add("[this + " + (4 * pos) + "] = " + rhs.second);
        }

        return r;
    }

    public SparrowStruct visit(ArrayAssignmentStatement n, SymbolTable st) {
        SparrowStruct r = new SparrowStruct();

        SparrowStruct val = n.f5.accept(this, st);
        r.first.addAll(val.first);
        SparrowStruct idx = n.f2.accept(this, st);
        r.first.addAll(idx.first);
        SparrowStruct arr = visitId(n.f0, st);
        r.first.addAll(arr.first);

        emitBoundsCheck(r.first, arr.second, idx.second);

        String c4 = fresh(); 
        r.first.add(c4 + " = 4");
        String off = fresh(); 
        r.first.add(off + " = " + c4 + " * " + idx.second);
        r.first.add(off + " = " + off + " + " + c4);
        String elem = fresh(); 
        r.first.add(elem + " = " + arr.second + " + " + off);
        r.first.add("[" + elem + " + 0] = " + val.second);
        return r;
    }

    public SparrowStruct visit(IfStatement n, SymbolTable st) {
        SparrowStruct r = new SparrowStruct();
        SparrowStruct cond = n.f2.accept(this, st);
        r.first.addAll(cond.first);

        String lbl = fresh();
        r.first.add("if0 " + cond.second + " goto " + lbl + "_else");

        SparrowStruct thenS = n.f4.accept(this, st);
        r.first.addAll(thenS.first);
        r.first.add("goto " + lbl + "_end");

        r.first.add(lbl + "_else:");
        SparrowStruct elseS = n.f6.accept(this, st);
        r.first.addAll(elseS.first);

        r.first.add(lbl + "_end:");
        return r;
    }

    public SparrowStruct visit(WhileStatement n, SymbolTable st) {
        SparrowStruct r = new SparrowStruct();
        String lbl = fresh();

        r.first.add(lbl + "_loop:");
        SparrowStruct cond = n.f2.accept(this, st);
        r.first.addAll(cond.first);
        r.first.add("if0 " + cond.second + " goto " + lbl + "_end");

        SparrowStruct body = n.f4.accept(this, st);
        r.first.addAll(body.first);
        r.first.add("goto " + lbl + "_loop");
        r.first.add(lbl + "_end:");
        return r;
    }

    public SparrowStruct visit(PrintStatement n, SymbolTable st) {
        SparrowStruct r = new SparrowStruct();
        SparrowStruct expr = n.f2.accept(this, st);
        r.first.addAll(expr.first);
        r.first.add("print(" + expr.second + ")");
        return r;
    }

    public SparrowStruct visit(Expression n, SymbolTable st) {
        return n.f0.choice.accept(this, st);
    }

    public SparrowStruct visit(PrimaryExpression n, SymbolTable st) {
        return n.f0.choice.accept(this, st);
    }

    public SparrowStruct visit(AndExpression n, SymbolTable st) {
        SparrowStruct r = new SparrowStruct();
        SparrowStruct l = n.f0.accept(this, st);
        r.first.addAll(l.first);

        String res = fresh();
        String lbl = fresh();
        r.first.add(res + " = 0");
        r.first.add("if0 " + l.second + " goto " + lbl + "_short");

        SparrowStruct rhs = n.f2.accept(this, st);
        r.first.addAll(rhs.first);
        r.first.add(res + " = " + rhs.second);

        r.first.add(lbl + "_short:");
        r.second = res;
        return r;
    }

    public SparrowStruct visit(CompareExpression n, SymbolTable st) {
        return binop(n.f0.accept(this,st), n.f2.accept(this,st), "<");
    }

    public SparrowStruct visit(PlusExpression n, SymbolTable st) {
        return binop(n.f0.accept(this,st), n.f2.accept(this,st), "+");
    }

    public SparrowStruct visit(MinusExpression n, SymbolTable st) {
        return binop(n.f0.accept(this,st), n.f2.accept(this,st), "-");
    }

    public SparrowStruct visit(TimesExpression n, SymbolTable st) {
        return binop(n.f0.accept(this,st), n.f2.accept(this,st), "*");
    }

    private SparrowStruct binop(SparrowStruct l, SparrowStruct r, String op) {
        SparrowStruct res = new SparrowStruct();
        res.first.addAll(l.first);
        res.first.addAll(r.first);
        res.second = fresh();
        res.first.add(res.second + " = " + l.second + " " + op + " " + r.second);
        return res;
    }

    public SparrowStruct visit(NotExpression n, SymbolTable st) {
        SparrowStruct r = new SparrowStruct();
        SparrowStruct e = n.f1.accept(this, st);
        r.first.addAll(e.first);
        String one = fresh(); 
        r.first.add(one + " = 1");
        r.second = fresh();
        r.first.add(r.second + " = " + one + " - " + e.second);
        return r;
    }

    public SparrowStruct visit(BracketExpression n, SymbolTable st) {
        return n.f1.accept(this, st);
    }

    public SparrowStruct visit(ArrayLookup n, SymbolTable st) {
        SparrowStruct r = new SparrowStruct();
        SparrowStruct idx = n.f2.accept(this, st);
        r.first.addAll(idx.first);
        SparrowStruct arr = n.f0.accept(this, st);
        r.first.addAll(arr.first);

        emitBoundsCheck(r.first, arr.second, idx.second);

        String c4 = fresh(); 
        r.first.add(c4 + " = 4");
        String off = fresh(); 
        r.first.add(off + " = " + c4 + " * " + idx.second);
        r.first.add(off + " = " + off + " + " + c4);
        String elem = fresh(); 
        r.first.add(elem + " = " + arr.second + " + " + off);
        r.first.add(elem + " = [" + elem + " + 0]");
        r.second = elem;
        return r;
    }

    public SparrowStruct visit(ArrayLength n, SymbolTable st) {
        SparrowStruct r = new SparrowStruct();
        SparrowStruct arr = n.f0.accept(this, st);
        r.first.addAll(arr.first);
        String len = fresh();
        r.first.add(len + " = [" + arr.second + " + 0]");
        r.second = len;
        return r;
    }

    public SparrowStruct visit(MessageSend n, SymbolTable st) {
        SparrowStruct r = new SparrowStruct();
        SparrowStruct obj = n.f0.accept(this, st);
        r.first.addAll(obj.first);

        String cn = obj.rawClassName;
        String mName = n.f2.f0.toString();
        ClassStruct cls = st.getClass(cn);
        int mPos = cls.methodPos.get(mName);
        MethodStruct callee = cls.getMethods().get(mName);

        String vmt = fresh(); 
        r.first.add(vmt + " = [" + obj.second + " + 0]");
        String fptr = fresh(); 
        r.first.add(fptr + " = [" + vmt + " + " + (4*mPos) + "]");

        SparrowStruct args = n.f4.accept(this, st);

        for (ArrayList<String> code : args.optionalList) {
            r.first.addAll(code);
        }

        String res = fresh();
        StringBuilder call = new StringBuilder();
        call.append(res).append(" = call ").append(fptr).append("(").append(obj.second);

        for (String arg : args.optionalResult) {
            call.append(" ").append(arg);
        }

        call.append(")");
        r.first.add(call.toString());
        r.second = res;

        if (callee.getReturnType().classType) {
            r.rawClassName = callee.getReturnType().type;
        }

        return r;
    }

    public SparrowStruct visit(IntegerLiteral n, SymbolTable st) {
        SparrowStruct r = new SparrowStruct();
        r.second = fresh();
        r.first.add(r.second + " = " + n.f0.toString());
        return r;
    }

    public SparrowStruct visit(TrueLiteral n, SymbolTable st) {
        SparrowStruct r = new SparrowStruct();
        r.second = fresh(); 
        r.first.add(r.second + " = 1");
        return r;
    }

    public SparrowStruct visit(FalseLiteral n, SymbolTable st) {
        SparrowStruct r = new SparrowStruct();
        r.second = fresh(); 
        r.first.add(r.second + " = 0");
        return r;
    }

    public SparrowStruct visit(ThisExpression n, SymbolTable st) {
        SparrowStruct r = new SparrowStruct();
        r.second = "this";
        r.rawClassName = (currentClass != null) ? currentClass.getClassName() : "";
        return r;
    }

    public SparrowStruct visit(Identifier n, SymbolTable st) {
        return visitId(n, st);
    }

    public SparrowStruct visit(ArrayAllocationExpression n, SymbolTable st) {
        SparrowStruct r = new SparrowStruct();
        SparrowStruct size = n.f3.accept(this, st);
        r.first.addAll(size.first);

        String c1 = fresh(); 
        r.first.add(c1 + " = 1");
        String c4 = fresh(); 
        r.first.add(c4 + " = 4");
        String total = fresh();
        r.first.add(total + " = " + size.second + " + " + c1);
        r.first.add(total + " = " + total + " * " + c4);

        String arr = fresh();
        r.first.add(arr + " = alloc(" + total + ")");
        r.first.add("[" + arr + " + 0] = " + size.second);
        r.second = arr;
        return r;
    }

    public SparrowStruct visit(AllocationExpression n, SymbolTable st) {
        SparrowStruct r = new SparrowStruct();
        String cn = n.f1.f0.toString();
        ClassStruct cls = st.getClass(cn);

        int nFields = 0;
        for (Integer pos : cls.fieldPos.values()) {
            if (pos > nFields) nFields = pos;
        }
        int nMethods = cls.methodPos.size();

        String objSize = fresh();
        r.first.add(objSize + " = " + (4 * (nFields + 1)));
        String obj = fresh();
        r.first.add(obj + " = alloc(" + objSize + ")");

        if (nMethods > 0) {
            String vmtSize = fresh();
            r.first.add(vmtSize + " = " + (4 * nMethods));
            String vmt = fresh();
            r.first.add(vmt + " = alloc(" + vmtSize + ")");

            for (Map.Entry<String,Integer> e : cls.methodPos.entrySet()) {
                String mName = e.getKey();
                int mPos = e.getValue();
                String defClass = findDefiningClass(cn, mName, st);
                String fptr = fresh();
                r.first.add(fptr + " = @" + defClass + mName);
                r.first.add("[" + vmt + " + " + (4 * mPos) + "] = " + fptr);
            }

            r.first.add("[" + obj + " + 0] = " + vmt);
        }

        r.second = obj;
        r.rawClassName = cn;
        return r;
    }

    public SparrowStruct visit(ExpressionList n, SymbolTable st) {
        SparrowStruct r = new SparrowStruct();
        SparrowStruct first = n.f0.accept(this, st);
        r.optionalList.add(first.first);
        r.optionalResult.add(first.second);

        if (n.f1.present()) {
            Enumeration<Node> e = n.f1.elements();

            while (e.hasMoreElements()) {
                SparrowStruct rest = e.nextElement().accept(this, st);
                r.optionalList.add(rest.first);
                r.optionalResult.add(rest.second);
            }
        }

        return r;
    }

    public SparrowStruct visit(ExpressionRest n, SymbolTable st) {
        return n.f1.accept(this, st);
    }

    public SparrowStruct visit(NodeListOptional n, SymbolTable st) {
        SparrowStruct r = new SparrowStruct();

        if (n.present()) {
            Enumeration<Node> e = n.elements();

            while (e.hasMoreElements()) {
                SparrowStruct s = e.nextElement().accept(this, st);
                r.optionalList.add(s.first);
                r.optionalResult.add(s.second);
            }
        }

        return r;
    }

    public SparrowStruct visit(NodeOptional n, SymbolTable st) {
        if (n.present()) {
            return n.node.accept(this, st);
        }

        return new SparrowStruct();
    }

    private boolean isLocalVar(String id) {
        return currentMethod != null && currentMethod.getLocalVariables().containsKey(id);
    }

    private boolean isField(String id) {
        return currentClass != null && currentClass.fieldPos.containsKey(id);
    }

    private void emitBoundsCheck(ArrayList<String> code, String arrVar, String idxVar) {
        String lbl = fresh();
        String c0 = fresh(); 
        code.add(c0 + " = 0");
        String c1 = fresh(); 
        code.add(c1 + " = 1");
        String nm1 = fresh(); 
        code.add(nm1 + " = " + c0 + " - " + c1);
        String lo = fresh(); 
        code.add(lo + " = " + nm1 + " < " + idxVar);
        String len = fresh(); 
        code.add(len + " = [" + arrVar + " + 0]");
        String hi = fresh(); 
        code.add(hi + " = " + idxVar + " < " + len);
        String ok = fresh(); 
        code.add(ok + " = " + lo + " * " + hi);
        code.add("if0 " + ok + " goto " + lbl + "_err");
        code.add("goto " + lbl + "_ok");
        code.add(lbl + "_err:");
        code.add("error(\"array index out of bounds\")");
        code.add(lbl + "_ok:");
    }

    private SparrowStruct visitId(Identifier n, SymbolTable st) {
        SparrowStruct r = new SparrowStruct();
        String id = n.f0.toString();

        if (isLocalVar(id)) {
            r.second = mangle(id);
            TypeStruct t = currentMethod.getLocalVariables().get(id);

            if (t.classType) {
                r.rawClassName = t.type;
            }
        } else if (isField(id)) {
            int pos = currentClass.fieldPos.get(id);
            String v = fresh();
            r.first.add(v + " = [this + " + (4 * pos) + "]");
            r.second = v;
            TypeStruct t = currentClass.getFields().get(id);

            if (t != null && t.classType) {
                r.rawClassName = t.type;
            }
        } else {
            r.second = id;
        }

        return r;
    }

    private String findDefiningClass(String cn, String mName, SymbolTable st) {
        ClassStruct cls = st.getClass(cn);

        while (cls != null) {
            if (!cls.parentMethods.contains(mName)) {
                return cls.getClassName();
            }

            String parent = cls.getParent();

            if (parent == null) {
                break;
            }

            cls = st.getClass(parent);
        }

        return cn;
    }
}
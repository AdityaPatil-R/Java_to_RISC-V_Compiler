package typecheck;

import java.util.*;
import java.io.InputStream;
import minijava.MiniJavaParser;
import minijava.syntaxtree.*;
import minijava.visitor.GJVoidDepthFirst;
import minijava.visitor.GJDepthFirst;

public class Typecheck {
    public static void main(String[] args) {
        try {
            InputStream in = System.in;
            new MiniJavaParser(in);
            Goal root = MiniJavaParser.Goal();
            
            ClassVisitor classVisitor = new ClassVisitor();
            root.accept(classVisitor, null);
            
            Map<String, ClassInfo> classInfos = classVisitor.getClassInfos();
            List<String> classNames = new ArrayList<>(classInfos.keySet());

            for (String name : classNames) {
                String parent = classInfos.get(name).getParent();

                if (parent != null && !classInfos.containsKey(parent)) {
                    System.out.println("Type error");
                    System.exit(1);
                }
            }

            int n = classNames.size();
            boolean[][] isSubtype = new boolean[n][n];
            
            for (int i = 0; i < n; i++) {
                isSubtype[i][i] = true;
                String className = classNames.get(i);
                ClassInfo info = classInfos.get(className);

                if (info.getParent() != null && classNames.contains(info.getParent())) {
                    int j = classNames.indexOf(info.getParent());
                    isSubtype[i][j] = true;
                }
            }
            
            for (int k = 0; k < n; k++) {
                for (int i = 0; i < n; i++) {
                    for (int j = 0; j < n; j++) {
                        if (isSubtype[i][k] && isSubtype[k][j]) {
                            isSubtype[i][j] = true;
                        }
                    }
                }
            }
            
            for (int i = 0; i < n; i++) {
                for (int j = 0; j < n; j++) {
                    if (i != j && isSubtype[i][j] && isSubtype[j][i]) {
                        System.out.println("Type error");
                        System.exit(1);
                    }
                }
            }

            classVisitor.flatten();
            classVisitor.validateTypes();

            TypeVisitor typeVisitor = new TypeVisitor(classInfos, classNames, isSubtype);
            root.accept(typeVisitor, null);
            
            System.out.println("Program type checked successfully");
        } catch (Exception e) {
            System.out.println("Type error");
        }
    }
}

class MethodInfo {
    private String returnType;
    private String[] argTypes;
    
    MethodInfo(String returnType, String[] argTypes) {
        this.returnType = returnType;
        this.argTypes = argTypes;
    }
    
    String getReturnType() { 
        return returnType; 
    }

    String[] getArgTypes() { 
        return argTypes; 
    }
}

class ClassInfo {
    private String name;
    private String parent;
    private HashMap<String, String> fields = new HashMap<>();
    private HashMap<String, MethodInfo> methods = new HashMap<>();
    
    ClassInfo(String name) { 
        this.name = name; 
    }
    
    String getName() { 
        return name; 
    }

    String getParent() { 
        return parent; 
    }

    void setParent(String parent) { 
        this.parent = parent; 
    }

    HashMap<String, String> getFields() { 
        return fields; 
    }

    HashMap<String, MethodInfo> getMethods() { 
        return methods; 
    }
}

class ClassVisitor extends GJVoidDepthFirst<Object> {
    private Map<String, ClassInfo> classInfos = new HashMap<>();
    private ClassInfo currentClass;
    private String currentMethod;
    
    Map<String, ClassInfo> getClassInfos() { 
        return classInfos; 
    }
    
    public void visit(MainClass n, Object argu) {
        String className = n.f1.f0.toString();
        ClassInfo info = new ClassInfo(className);
        classInfos.put(className, info);

        currentClass = info;
        currentMethod = "main";
        n.f14.accept(this, argu);
        currentClass = null;
        currentMethod = null;
    }
    
    public void visit(ClassDeclaration n, Object argu) {
        String className = n.f1.f0.toString();

        if (classInfos.containsKey(className)) {
            System.out.println("Type error");
            System.exit(1);
        }

        ClassInfo info = new ClassInfo(className);
        classInfos.put(className, info);
        
        currentClass = info;
        n.f3.accept(this, argu);
        n.f4.accept(this, argu);
        currentClass = null;
    }
    
    public void visit(ClassExtendsDeclaration n, Object argu) {
        String className = n.f1.f0.toString();
        String parentName = n.f3.f0.toString();
        
        if (classInfos.containsKey(className)) {
            System.out.println("Type error");
            System.exit(1);
        }

        ClassInfo info = new ClassInfo(className);
        info.setParent(parentName);
        classInfos.put(className, info);
        
        currentClass = info;
        n.f5.accept(this, argu);
        n.f6.accept(this, argu);
        currentClass = null;
    }
    
    public void visit(VarDeclaration n, Object argu) {
        String type = getTypeFromChoice(n.f0.f0);
        String name = n.f1.f0.toString();
        
        if (currentMethod == null) {
            if (currentClass.getFields().containsKey(name)) {
                System.out.println("Type error");
                System.exit(1);
            }

            currentClass.getFields().put(name, type);
        }
    }
    
    public void visit(MethodDeclaration n, Object argu) {
        String returnType = getTypeFromChoice(n.f1.f0);
        String methodName = n.f2.f0.toString();
        
        if (currentClass.getMethods().containsKey(methodName)) {
            System.out.println("Type error");
            System.exit(1);
        }
        
        currentMethod = methodName;
        List<String> paramTypes = new ArrayList<>();
        n.f4.accept(this, paramTypes);
        
        String[] params = paramTypes.toArray(new String[0]);
        MethodInfo method = new MethodInfo(returnType, params);
        currentClass.getMethods().put(methodName, method);
        
        n.f7.accept(this, argu);
        currentMethod = null;
    }
    
    public void visit(FormalParameter n, Object argu) {
        String type = getTypeFromChoice(n.f0.f0);
        List<String> paramTypes = (List<String>) argu;
        paramTypes.add(type);
    }

    void flatten() {
        Set<String> processed = new HashSet<>();
        boolean progress = true;

        while (progress) {
            progress = false;

            for (Map.Entry<String, ClassInfo> entry : classInfos.entrySet()) {
                String name = entry.getKey();
                ClassInfo info = entry.getValue();

                if (processed.contains(name)) {
                    continue;
                }

                String parent = info.getParent();

                if (parent == null || processed.contains(parent) || !classInfos.containsKey(parent)) {
                    if (parent != null && classInfos.containsKey(parent)) {
                        ClassInfo parentInfo = classInfos.get(parent);

                        for (Map.Entry<String, String> field : parentInfo.getFields().entrySet()) {
                            if (!info.getFields().containsKey(field.getKey())) {
                                info.getFields().put(field.getKey(), field.getValue());
                            }
                        }

                        for (Map.Entry<String, MethodInfo> method : parentInfo.getMethods().entrySet()) {
                            String methodName = method.getKey();
                            MethodInfo parentMethod = method.getValue();
                            MethodInfo childMethod = info.getMethods().get(methodName);

                            if (childMethod != null) {
                                if (!Arrays.equals(childMethod.getArgTypes(), parentMethod.getArgTypes()) ||
                                    !childMethod.getReturnType().equals(parentMethod.getReturnType())) {
                                    System.out.println("Type error");
                                    System.exit(1);
                                }
                            } else {
                                info.getMethods().put(methodName, parentMethod);
                            }
                        }
                    }

                    processed.add(name);
                    progress = true;
                }
            }
        }
    }

    void validateTypes() {
        Set<String> valid = new HashSet<>(classInfos.keySet());
        valid.add("int");
        valid.add("boolean");
        valid.add("int[]");

        for (ClassInfo info : classInfos.values()) {
            for (String t : info.getFields().values()) {
                if (!valid.contains(t)) { 
                    System.out.println("Type error"); 
                    System.exit(1); 
                }
            }

            for (MethodInfo m : info.getMethods().values()) {
                if (!valid.contains(m.getReturnType())) { 
                    System.out.println("Type error"); 
                    System.exit(1); 
                }

                for (String t : m.getArgTypes()) {
                    if (!valid.contains(t)) { 
                        System.out.println("Type error"); 
                        System.exit(1); 
                    }
                }
            }
        }
    }

    private String getTypeFromChoice(Object choice) {
        if (choice instanceof NodeChoice) {
            NodeChoice nc = (NodeChoice) choice;

            if (nc.which == 0) {
                return "int[]";
            } else if (nc.which == 1) {
                return "boolean";
            } else if (nc.which == 2) {
                return "int";
            } else if (nc.which == 3) {
                Identifier id = (Identifier) nc.choice;
                return id.f0.toString();
            }
        }

        return "unknown";
    }
}

class TypeVisitor extends GJDepthFirst<String, Object> {
    private Map<String, ClassInfo> classInfos;
    private List<String> classNames;
    private boolean[][] isSubtype;

    private Stack<HashMap<String, String>> envStack = new Stack<>();
    private HashMap<String, String> currentEnv = new HashMap<>();
    private String currentClass;
    
    TypeVisitor(Map<String, ClassInfo> classInfos, List<String> classNames, boolean[][] isSubtype) {
        this.classInfos = classInfos;
        this.classNames = classNames;
        this.isSubtype = isSubtype;
    }
    
    public String visit(MainClass n, Object argu) {
        String className = n.f1.f0.toString();
        currentClass = className;
        
        currentEnv = new HashMap<>();
        String paramName = n.f11.f0.toString();
        currentEnv.put(paramName, "int[]");
        
        n.f15.accept(this, argu);
        
        currentClass = null;
        return null;
    }
    
    public String visit(ClassDeclaration n, Object argu) {
        String className = n.f1.f0.toString();
        currentClass = className;
        n.f4.accept(this, argu);
        currentClass = null;
        return null;
    }
    
    public String visit(ClassExtendsDeclaration n, Object argu) {
        String className = n.f1.f0.toString();
        currentClass = className;
        n.f6.accept(this, argu);
        currentClass = null;
        return null;
    }
    
    public String visit(MethodDeclaration n, Object argu) {
        String methodName = n.f2.f0.toString();
        ClassInfo classInfo = classInfos.get(currentClass);
        MethodInfo methodInfo = classInfo.getMethods().get(methodName);

        envStack.push(currentEnv);
        currentEnv = new HashMap<>(classInfos.get(currentClass).getFields());

        n.f4.accept(this, argu);
        n.f7.accept(this, argu);
        n.f8.accept(this, argu);
        
        String returnType = n.f10.accept(this, argu);
        String expectedType = methodInfo.getReturnType();
        
        if (!returnType.equals(expectedType) && !checkSubType(returnType, expectedType)) {
            System.out.println("Type error");
            System.exit(1);
        }
        
        currentEnv = envStack.pop();
        return null;
    }
    
    public String visit(VarDeclaration n, Object argu) {
        String type = getTypeFromChoice(n.f0.f0);
        String name = n.f1.f0.toString();
        currentEnv.put(name, type);
        return null;
    }

    public String visit(FormalParameter n, Object argu) {
        String type = getTypeFromChoice(n.f0.f0);
        String name = n.f1.f0.toString();
        currentEnv.put(name, type);
        return null;
    }

    public String visit(Block n, Object argu) {
        n.f1.accept(this, argu);
        return null;
    }
    
    public String visit(AssignmentStatement n, Object argu) {
        String id = n.f0.f0.toString();
        String lhsType = currentEnv.get(id);

        if (lhsType == null) {
            System.out.println("Type error");
            System.exit(1);
        }

        String rhsType = n.f2.accept(this, argu);

        if (!lhsType.equals(rhsType) && !checkSubType(rhsType, lhsType)) {
            System.out.println("Type error");
            System.exit(1);
        }

        return null;
    }
    
    public String visit(ArrayAssignmentStatement n, Object argu) {
        String id = n.f0.f0.toString();
        String arrType = currentEnv.get(id);

        if (arrType == null || !arrType.equals("int[]")) {
            System.out.println("Type error");
            System.exit(1);
        }
        
        String indexType = n.f2.accept(this, argu);

        if (!indexType.equals("int")) {
            System.out.println("Type error");
            System.exit(1);
        }
        
        String valType = n.f5.accept(this, argu);

        if (!valType.equals("int")) {
            System.out.println("Type error");
            System.exit(1);
        }

        return null;
    }
    
    public String visit(IfStatement n, Object argu) {
        String condType = n.f2.accept(this, argu);

        if (!condType.equals("boolean")) {
            System.out.println("Type error");
            System.exit(1);
        }
        
        envStack.push(currentEnv);
        currentEnv = new HashMap<>(currentEnv);
        n.f4.accept(this, argu);
        currentEnv = envStack.pop();
        
        envStack.push(currentEnv);
        currentEnv = new HashMap<>(currentEnv);
        n.f6.accept(this, argu);
        currentEnv = envStack.pop();
        
        return null;
    }
    
    public String visit(WhileStatement n, Object argu) {
        String condType = n.f2.accept(this, argu);

        if (!condType.equals("boolean")) {
            System.out.println("Type error");
            System.exit(1);
        }

        n.f4.accept(this, argu);
        return null;
    }
    
    public String visit(PrintStatement n, Object argu) {
        String type = n.f2.accept(this, argu);

        if (!type.equals("int")) {
            System.out.println("Type error");
            System.exit(1);
        }

        return null;
    }
    
    public String visit(AndExpression n, Object argu) {
        String left = n.f0.accept(this, argu);
        String right = n.f2.accept(this, argu);

        if (!left.equals("boolean") || !right.equals("boolean")) {
            System.out.println("Type error");
            System.exit(1);
        }

        return "boolean";
    }
    
    public String visit(CompareExpression n, Object argu) {
        String left = n.f0.accept(this, argu);
        String right = n.f2.accept(this, argu);

        if (!left.equals("int") || !right.equals("int")) {
            System.out.println("Type error");
            System.exit(1);
        }

        return "boolean";
    }
    
    public String visit(PlusExpression n, Object argu) {
        String left = n.f0.accept(this, argu);
        String right = n.f2.accept(this, argu);

        if (!left.equals("int") || !right.equals("int")) {
            System.out.println("Type error");
            System.exit(1);
        }

        return "int";
    }
    
    public String visit(MinusExpression n, Object argu) {
        String left = n.f0.accept(this, argu);
        String right = n.f2.accept(this, argu);

        if (!left.equals("int") || !right.equals("int")) {
            System.out.println("Type error");
            System.exit(1);
        }

        return "int";
    }
    
    public String visit(TimesExpression n, Object argu) {
        String left = n.f0.accept(this, argu);
        String right = n.f2.accept(this, argu);

        if (!left.equals("int") || !right.equals("int")) {
            System.out.println("Type error");
            System.exit(1);
        }

        return "int";
    }
    
    public String visit(ArrayLookup n, Object argu) {
        String array = n.f0.accept(this, argu);
        String index = n.f2.accept(this, argu);

        if (!array.equals("int[]") || !index.equals("int")) {
            System.out.println("Type error");
            System.exit(1);
        }

        return "int";
    }
    
    public String visit(ArrayLength n, Object argu) {
        String array = n.f0.accept(this, argu);

        if (!array.equals("int[]")) {
            System.out.println("Type error");
            System.exit(1);
        }

        return "int";
    }
    
    public String visit(MessageSend n, Object argu) {
        String objType = n.f0.accept(this, argu);

        if (objType == null || !classInfos.containsKey(objType)) {
            System.out.println("Type error");
            System.exit(1);
        }
        
        String methodName = n.f2.f0.toString();
        MethodInfo methodInfo = classInfos.get(objType).getMethods().get(methodName);

        if (methodInfo == null) {
            System.out.println("Type error");
            System.exit(1);
        }
        
        String[] expectedArgs = methodInfo.getArgTypes();
        List<String> actualArgs = new ArrayList<>();

        if (n.f4.present()) {
            ExpressionList el = (ExpressionList) n.f4.node;
            actualArgs.add(el.f0.accept(this, argu));
            java.util.Enumeration<?> e = el.f1.elements();

            while (e.hasMoreElements()) {
                ExpressionRest er = (ExpressionRest) e.nextElement();
                actualArgs.add(er.f1.accept(this, argu));
            }
        }

        if (actualArgs.size() != expectedArgs.length) {
            System.out.println("Type error");
            System.exit(1);
        }

        for (int i = 0; i < expectedArgs.length; i++) {
            String actual = actualArgs.get(i);
            String expected = expectedArgs[i];

            if (!actual.equals(expected) && !checkSubType(actual, expected)) {
                System.out.println("Type error");
                System.exit(1);
            }
        }

        return methodInfo.getReturnType();
    }
    
    public String visit(Identifier n, Object argu) {
        String name = n.f0.toString();

        if (classInfos.containsKey(name)) {
            return name;
        }

        String type = currentEnv.get(name);

        if (type == null) {
            System.out.println("Type error");
            System.exit(1);
        }

        return type;
    }
    
    public String visit(IntegerLiteral n, Object argu) { 
        return "int"; 
    }

    public String visit(TrueLiteral n, Object argu) { 
        return "boolean"; 
    }

    public String visit(FalseLiteral n, Object argu) { 
        return "boolean"; 
    }
    
    public String visit(ArrayAllocationExpression n, Object argu) {
        String size = n.f3.accept(this, argu);

        if (!size.equals("int")) {
            System.out.println("Type error");
            System.exit(1);
        }

        return "int[]";
    }
    
    public String visit(AllocationExpression n, Object argu) {
        String className = n.f1.f0.toString();

        if (!classInfos.containsKey(className)) {
            System.out.println("Type error");
            System.exit(1);
        }

        return className;
    }
    
    public String visit(NotExpression n, Object argu) {
        String type = n.f1.accept(this, argu);

        if (!type.equals("boolean")) {
            System.out.println("Type error");
            System.exit(1);
        }

        return "boolean";
    }
    
    public String visit(ThisExpression n, Object argu) {
        return currentClass;
    }
    
    public String visit(BracketExpression n, Object argu) {
        return n.f1.accept(this, argu);
    }
    
    public String visit(Expression n, Object argu) {
        return n.f0.accept(this, argu);
    }
    
    public String visit(PrimaryExpression n, Object argu) {
        return n.f0.accept(this, argu);
    }
    
    public String visit(ExpressionRest n, Object argu) {
        return n.f1.accept(this, argu);
    }
    
    private boolean checkSubType(String sub, String sup) {
        int subIdx = classNames.indexOf(sub);
        int supIdx = classNames.indexOf(sup);
        
        if (subIdx < 0 || supIdx < 0) {
            return false;
        }

        return isSubtype[subIdx][supIdx];
    }
    
    private String getTypeFromChoice(Object choice) {
        if (choice instanceof NodeChoice) {
            NodeChoice nc = (NodeChoice) choice;
            
            if (nc.which == 0) {
                return "int[]";
            } else if (nc.which == 1) {
                return "boolean";
            } else if (nc.which == 2) {
                return "int";
            } else if (nc.which == 3) {
                Identifier id = (Identifier) nc.choice;
                return id.f0.toString();
            }
        }
        
        return "unknown";
    }
}
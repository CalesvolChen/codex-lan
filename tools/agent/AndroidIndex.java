import com.sun.source.tree.*;
import com.sun.source.util.*;
import javax.lang.model.element.*;
import javax.lang.model.type.*;
import javax.lang.model.util.*;
import javax.tools.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Compile-time symbol bindings for the flat Android source tree. No code generation. */
public class AndroidIndex extends TreePathScanner<Void, Void> {
    final Trees trees;
    final Elements elements;
    final Types types;
    final PrintWriter out;
    CompilationUnitTree unit;
    String caller = "<initializer>";
    final Set<Element> local = new HashSet<>();
    final Map<Element,String> declarations = new HashMap<>();

    AndroidIndex(JavacTask task, PrintWriter out) {
        this.trees = Trees.instance(task);
        this.elements = task.getElements();
        this.types = task.getTypes();
        this.out = out;
    }

    String location(Tree t) {
        long offset = trees.getSourcePositions().getStartPosition(unit, t);
        return "android/" + Path.of(unit.getSourceFile().toUri()).getFileName()
            + "\t" + unit.getLineMap().getLineNumber(offset) + "\t" + unit.getLineMap().getColumnNumber(offset);
    }

    String name(Element e) {
        return e instanceof TypeElement t ? t.getQualifiedName().toString().replaceFirst("^lan\\.codex\\.mobile\\.", "")
            : name(e.getEnclosingElement()) + "." + e.getSimpleName();
    }

    void record(Tree tree, boolean declare) {
        Element e = trees.getElement(getCurrentPath());
        if (e == null || trees.getSourcePositions().getStartPosition(unit, tree) < 0) return;
        if (declare) {
            if (!(e instanceof TypeElement || e.getEnclosingElement() instanceof TypeElement)) return;
            if (!(e instanceof TypeElement) && !local.contains(e.getEnclosingElement())) return;
            if (e instanceof TypeElement t && t.getQualifiedName().isEmpty()) return;
            local.add(e);
            String key = name(e) + "\t" + (e instanceof ExecutableElement ? e : e.getSimpleName());
            declarations.put(e, key);
            out.println("D\t" + key + "\t" + location(tree) + "\t" + e.getKind());
        } else if (local.contains(e)) {
            out.println("R\t" + declarations.get(e) + "\t" + location(tree) + "\t" + caller);
        }
    }

    boolean collecting;
    void implementations(Tree t, TypeElement owner, ExecutableElement method) {
        var todo = new ArrayDeque<TypeMirror>(types.directSupertypes(owner.asType()));
        var seen = new HashSet<Element>();
        while (!todo.isEmpty()) {
            TypeMirror parent = todo.removeFirst();
            Element base = types.asElement(parent);
            if (base == null || !seen.add(base)) continue;
            todo.addAll(types.directSupertypes(parent));
            if (!local.contains(base)) continue;
            var targets = method == null ? List.of(base) : base.getEnclosedElements();
            for (Element candidate : targets) {
                if (!local.contains(candidate)) continue;
                if (method != null && (!(candidate instanceof ExecutableElement m)
                        || !elements.overrides(method, m, owner))) continue;
                String label = owner.getQualifiedName().isEmpty() ? caller + ".<anonymous>" : name(owner);
                out.println("I\t" + declarations.get(candidate) + "\t" + location(t)
                    + "\t" + label + (method == null ? "" : "." + method.getSimpleName()));
            }
        }
    }
    public Void visitClass(ClassTree t, Void p) {
        if (collecting) record(t, true);
        else if (trees.getElement(getCurrentPath()) instanceof TypeElement owner)
            implementations(t, owner, null);
        String previous = caller;
        if (!t.getSimpleName().isEmpty()) caller = t.getSimpleName() + ".<initializer>";
        super.visitClass(t, p);
        caller = previous;
        return null;
    }
    public Void visitMethod(MethodTree t, Void p) {
        if (collecting) record(t, true);
        String previous = caller;
        Element e = trees.getElement(getCurrentPath());
        if (!collecting && e instanceof ExecutableElement method && e.getKind() == ElementKind.METHOD)
            implementations(t, (TypeElement)e.getEnclosingElement(), method);
        caller = declarations.containsKey(e) ? name(e) : previous;
        super.visitMethod(t, p);
        caller = previous;
        return null;
    }
    public Void visitVariable(VariableTree t, Void p) {
        if (collecting) record(t, true);
        return super.visitVariable(t, p);
    }
    public Void visitIdentifier(IdentifierTree t, Void p) {
        if (!collecting) record(t, false);
        return super.visitIdentifier(t, p);
    }
    public Void visitMemberSelect(MemberSelectTree t, Void p) {
        if (!collecting) record(t, false);
        return super.visitMemberSelect(t, p);
    }
    public Void visitMemberReference(MemberReferenceTree t, Void p) {
        if (!collecting) record(t, false);
        return super.visitMemberReference(t, p);
    }

    public static void main(String[] args) throws Exception {
        JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
        var errors = new DiagnosticCollector<JavaFileObject>();
        try (var files = javac.getStandardFileManager(errors, Locale.ROOT, StandardCharsets.UTF_8);
             var out = new PrintWriter(System.out, false, StandardCharsets.UTF_8)) {
            var task = (JavacTask)javac.getTask(null, files, errors,
                List.of("--release", "11", "-proc:none", "-classpath", args[0]), null,
                files.getJavaFileObjectsFromStrings(Arrays.asList(args).subList(1, args.length)));
            var units = task.parse();
            task.analyze();
            int count = 0;
            for (var d : errors.getDiagnostics()) if (d.getKind() == Diagnostic.Kind.ERROR) {
                if (count++ < 10) System.err.println(d.getCode() + " " +
                    (d.getSource() == null ? "" : Path.of(d.getSource().toUri()).getFileName()) + ":" + d.getLineNumber());
            }
            if (count != 0) throw new IOException("Java errors: " + count);
            if (task.getElements().getTypeElement("android.app.Activity") == null)
                throw new IOException("Missing Android SDK");
            var scan = new AndroidIndex(task, out);
            for (var pass : List.of(true, false)) {
                scan.collecting = pass;
                for (var u : units) {
                    scan.unit = u;
                    scan.scan(u, null);
                }
            }
        }
    }
}

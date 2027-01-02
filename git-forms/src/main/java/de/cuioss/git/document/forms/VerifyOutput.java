/*
 * Copyright © 2026-present CUI-OpenSource-Software (info@cuioss.de)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package de.cuioss.git.document.forms;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.PrintStream;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.RefusingFS;
import de.cuioss.git.document.store.StoreOutcome;
import org.eclipse.jgit.lib.Repository;

/**
 * The main class of the check of the generated output (GDR-FORMS-4), runnable from CI without the application:
 *
 * <pre>
 * java ... de.cuioss.git.document.forms.VerifyOutput [--path &lt;path&gt;] [--clause &lt;place&gt;:&lt;keyword&gt;]... &lt;git-dir&gt; &lt;revision&gt; &lt;collection&gt; &lt;schema-file&gt; &lt;template-file&gt; &lt;workflow-file&gt;
 * </pre>
 *
 * It describes the kind to check by its arguments, so it needs neither the configuration of the kinds nor the
 * repository registry: the collection, and the schema, the
 * template and the workflow unit files (the unit names the state of a document, which a template may print; it is read
 * in the dialect of the library, {@link DocumentDialect#standard()}, with the clauses of the application the run
 * declares), read from
 * the file system, never through a symbolic link in any component of the path as given, the
 * parent directories included, and bounded at {@value DocumentTemplate#MAX_TEMPLATE_BYTES} bytes each (the
 * package-private {@code LocalFiles}). It opens the repository at {@code <git-dir>} on a {@link RefusingFS},
 * runs {@link OutputCheck} on the commit of {@code <revision>}, below the path of the alias the option
 * {@value PathOption#NAME} names, prints one line per mismatching output path to
 * standard output and, once the outputs are compared, the number of outputs it checked to standard error, as
 * {@code checked: <n>}. A run that checked no output is no passed check: a collection the commit holds no document
 * of, a mistyped or renamed one included, ends it with {@code 2} and the line {@value #NOTHING_CHECKED}, also for a
 * repository that holds no document of the collection yet. It exits with
 * <ul>
 * <li>{@code 0} when it checked at least one output and every checked output matches its data,</li>
 * <li>{@code 1} when an output mismatches or is missing, and</li>
 * <li>{@code 2} for a run that checked no output, a usage error, an argument that is no valid path, a schema or template file that is missing, a
 * symbolic link or reached through one, larger than {@value DocumentTemplate#MAX_TEMPLATE_BYTES} bytes or refused, a collection that is no
 * name segment, a repository that cannot be opened, or any other non-success, printed to standard error as
 * {@code <outcome> <detail>}.</li>
 * </ul>
 * The option {@value PathOption#CLAUSE} declares a clause of the application, as {@code <place>:<keyword>} with the
 * place {@value PathOption#HEADER}, {@value PathOption#STATE} or {@value PathOption#ACT}, once per clause and in any
 * order with {@value PathOption#NAME} (ADR-0016): the clause is read with any value and never interpreted. A unit
 * with a clause the run does not declare is refused, so a misspelled keyword is found; a value that names no such
 * place, or a keyword the dialect does not take, is a usage error that does not repeat the value. An application
 * with a main class of its own passes its dialect instead
 * ({@link #run(String[], PrintStream, PrintStream, DocumentDialect)}).
 * <p>
 * It needs no network. Nothing printed names data, a pseudonym or a secret: a mismatch names the output path, a
 * refusal names the argument or a path of the commit and the problem; data nested deeper than the nesting limit of the
 * data model is such a refusal, {@code MALFORMED} naming the limit. Every printed line is one line: a backslash of a path
 * or a detail is printed as {@code \\}, a control character, a format
 * character, a line or a paragraph separator and an unpaired surrogate as {@code \}{@code uXXXX} per UTF-16 unit,
 * so a path that holds a line feed cannot split into two lines a CI consumer would read as two paths. Standard output
 * and standard error are written in UTF-8 and flushed per line.
 *
 * @since 0.1
 */
public final class VerifyOutput {

    /** The exit code of a check that checked at least one output and whose outputs all match. */
    public static final int MATCHING = 0;

    /** The exit code of a check that found a mismatching output. */
    public static final int MISMATCHING = 1;

    /** The exit code of a usage error, a non-success or a check that checked no output. */
    public static final int FAILED = 2;

    /** The start of the line that tells how many outputs a run checked, followed by the number. */
    static final String CHECKED = "checked: ";

    /** The diagnostic of a run whose commit holds no document of the collection; it does not carry the argument. */
    static final String NOTHING_CHECKED = GitOutcome.NOT_FOUND + " collection: the commit holds no document of it";

    /** The usage line printed for a usage error. */
    static final String USAGE = "usage: VerifyOutput [--path <path>] [--clause <place>:<keyword>]... <git-dir> <revision>"
            + " <collection> <schema-file> <template-file> <workflow-file>";

    /** The diagnostic of an argument that is no valid path; it names neither the argument nor the path. */
    static final String INVALID_PATH = "MALFORMED arguments: not a valid path";

    /** The diagnostic of a git directory that holds no repository or cannot be opened. */
    static final String NOT_A_REPOSITORY = GitOutcome.NOT_A_REPOSITORY + " git-dir: not a repository";

    private static final int ARGUMENTS = 6;

    private static final PathOption.Shape OPTIONS = new PathOption.Shape(USAGE, false, Set.of(), Set.of());

    /** The name of the schema file argument, named in a refusal. */
    private static final String SCHEMA_FILE = "schema-file";

    /** The name of the template file argument, named in a refusal. */
    private static final String TEMPLATE_FILE = "template-file";

    /** The name of the workflow file argument, named in a refusal. */
    private static final String WORKFLOW_FILE = "workflow-file";

    /** The placeholder of a component of the kind the check never reads. */
    private static final String UNREAD = "-";

    private VerifyOutput() {
    }

    /**
     * Runs the check and exits the virtual machine with its exit code.
     *
     * @param args {@code [--path <path>] [--clause <place>:<keyword>]... <git-dir> <revision> <collection>
     *             <schema-file> <template-file> <workflow-file>}
     */
    public static void main(String[] args) {
        int code;
        try (var out = new PrintStream(new FileOutputStream(FileDescriptor.out), true, UTF_8);
             var err = new PrintStream(new FileOutputStream(FileDescriptor.err), true, UTF_8)) {
            code = run(args, out, err);
        }
        System.exit(code);
    }

    /**
     * Runs the check.
     *
     * @param args {@code [--path <path>] [--clause <place>:<keyword>]... <git-dir> <revision> <collection>
     *             <schema-file> <template-file> <workflow-file>}
     * @param out  where the mismatching output paths are printed
     * @param err  where the number of checked outputs, a usage error or a non-success is printed
     * @return {@value #MATCHING} when at least one output was checked and all match, {@value #MISMATCHING} when one
     *         mismatches, {@value #FAILED} for a run that checked none, a usage error or a non-success
     * @throws NullPointerException if an argument is {@code null}
     */
    public static int run(String[] args, PrintStream out, PrintStream err) {
        return run(args, out, err, DocumentDialect.standard());
    }

    /**
     * Runs the check with the dialect of an application, for an application with a main class of its own: the
     * workflow unit file is read in that dialect, so its clauses are read with their checks. A clause the option
     * {@value PathOption#CLAUSE} declares is added to it.
     *
     * @param args    the arguments of {@link #run(String[], PrintStream, PrintStream)}
     * @param out     where the mismatching output paths are printed
     * @param err     where the number of checked outputs, a usage error or a non-success is printed
     * @param dialect the dialect the unit is read in
     * @return the exit code of {@link #run(String[], PrintStream, PrintStream)}
     * @throws NullPointerException if an argument is {@code null}
     */
    public static int run(String[] args, PrintStream out, PrintStream err, DocumentDialect dialect) {
        return PathOption.run(args, new PathOption.Streams(out, err), dialect, OPTIONS, VerifyOutput::compare);
    }

    /** Runs the check on the arguments after the options. */
    private static int compare(PathOption placed, PrintStream out, PrintStream err) {
        String[] args = placed.arguments();
        if (args.length != ARGUMENTS) {
            err.println(USAGE);
            return FAILED;
        }
        Path gitDir;
        Path schemaFile;
        Path templateFile;
        Path workflowFile;
        try {
            gitDir = Path.of(args[0]);
            schemaFile = Path.of(args[3]);
            templateFile = Path.of(args[4]);
            workflowFile = Path.of(args[5]);
        } catch (InvalidPathException _) {
            err.println(INVALID_PATH);
            return FAILED;
        }
        FormsResult<byte[]> schemaContent = LocalFiles.read(null, schemaFile, SCHEMA_FILE,
                DocumentTemplate.MAX_TEMPLATE_BYTES);
        if (!schemaContent.isOk()) {
            return failed(err, schemaContent);
        }
        FormsResult<byte[]> templateContent = LocalFiles.read(null, templateFile, TEMPLATE_FILE,
                DocumentTemplate.MAX_TEMPLATE_BYTES);
        if (!templateContent.isOk()) {
            return failed(err, templateContent);
        }
        FormsResult<FormSchema> schema = FormSchema.parse(SCHEMA_FILE,
                Objects.requireNonNull(schemaContent.value()));
        if (!schema.isOk()) {
            return failed(err, schema);
        }
        FormsResult<DocumentTemplate> template = DocumentTemplate.parse(TEMPLATE_FILE,
                Objects.requireNonNull(templateContent.value()));
        if (!template.isOk()) {
            return failed(err, template);
        }
        FormsResult<byte[]> workflowContent = LocalFiles.read(null, workflowFile, WORKFLOW_FILE,
                DocumentUnits.MAX_FILE_BYTES);
        if (!workflowContent.isOk()) {
            return failed(err, workflowContent);
        }
        FormsResult<DocumentUnits> workflow = DocumentUnits.parse(WORKFLOW_FILE,
                Objects.requireNonNull(workflowContent.value()), placed.dialect());
        if (!workflow.isOk()) {
            return failed(err, workflow);
        }
        OutputCheck check;
        try {
            check = new OutputCheck(kind(args[2]).at(placed.path()),
                    Objects.requireNonNull(schema.value()), Objects.requireNonNull(workflow.value()),
                    template.value());
        } catch (IllegalArgumentException e) {
            // the message names the argument or the key of the schema and the rule, never a value
            err.println(printable(StoreOutcome.MALFORMED + " " + e.getMessage()));
            return FAILED;
        }
        Optional<Repository> opened = LocalFiles.repository(gitDir);
        if (opened.isEmpty()) {
            err.println(NOT_A_REPOSITORY);
            return FAILED;
        }
        try (Repository repository = opened.get()) {
            FormsResult<OutputCheck.Comparison> compared = check.compare(repository, args[1]);
            if (!compared.isOk()) {
                return failed(err, compared);
            }
            OutputCheck.Comparison comparison = Objects.requireNonNull(compared.value());
            var mismatching = comparison.mismatching();
            mismatching.forEach(path -> out.println(printable(path)));
            err.println(CHECKED + comparison.checked().size());
            if (comparison.checked().isEmpty()) {
                // a check that saw nothing does not answer that all is well
                err.println(NOTHING_CHECKED);
                return FAILED;
            }
            return mismatching.isEmpty() ? MATCHING : MISMATCHING;
        }
    }

    /**
     * The form of a text printed on one line: a backslash becomes {@code \\}, and a control character, a
     * format character such as a bidirectional override, a line or a paragraph separator and an unpaired surrogate
     * become {@code \}{@code uXXXX} with four hexadecimal digits, per UTF-16 unit. So a path that holds a line feed is
     * printed on one line, and two paths that differ are printed differently.
     *
     * @param text the text, a path of the commit or a detail naming one
     * @return the text with every such character escaped
     */
    static String printable(String text) {
        StringBuilder printed = new StringBuilder(text.length());
        text.codePoints().forEach(codePoint -> {
            if (codePoint == '\\') {
                printed.append("\\\\");
            } else if (isEscaped(codePoint)) {
                for (char unit : Character.toChars(codePoint)) {
                    printed.append(String.format(Locale.ROOT, "\\u%04x", (int) unit));
                }
            } else {
                printed.appendCodePoint(codePoint);
            }
        });
        return printed.toString();
    }

    /** Whether a code point would break the line, is a format character, which shows nothing itself, or is no character. */
    private static boolean isEscaped(int codePoint) {
        return switch (Character.getType(codePoint)) {
            case Character.CONTROL, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR, Character.FORMAT,
                 Character.SURROGATE -> true;
            default -> false;
        };
    }

    /**
     * The kind the arguments describe. Only the collection and the presence of a template shape the layout and the
     * check, the same for a numbered kind; the other components are placeholders the check never reads.
     */
    private static Kind kind(String collection) {
        return new Kind(collection, UNREAD, collection, SCHEMA_FILE, TEMPLATE_FILE, UNREAD, null);
    }

    /**
     * Prints a non-success as {@code <outcome> <detail>} on one line.
     *
     * @param err    where it is printed
     * @param result the non-success
     * @return {@value #FAILED}
     */
    static int failed(PrintStream err, FormsResult<?> result) {
        err.println(printable(TransitionOutcomes.name(result.outcome()) + " " + result.detail()));
        return FAILED;
    }
}

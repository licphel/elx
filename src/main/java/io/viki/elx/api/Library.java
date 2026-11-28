package io.viki.elx.api;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.LinkedHashSet;
import org.jspecify.annotations.Nullable;

/**
 * Mutable builder of named Java values and callbacks for Context installation.
 * Installing copies bindings, not their object state. Later builder changes require another
 * installation. Context-local Pins are rejected so the same definitions can be installed in
 * independent Contexts. Java callbacks and HostObjects remain shared Java instances.
 *
 * <p>Building and installing a Library are thread-confined; callers must externally coordinate
 * concurrent use. Shared callback state needs its own synchronization when Contexts run on
 * different threads.</p>
 */
public final class Library {
  final Map<String, @Nullable Object> definitions = new LinkedHashMap<>();

  private Library() {
  }

  /**
   * Creates an empty definition builder; standard built-ins do not need to be added here.
   *
   * @return new mutable Library
   */
  public static Library create() {
    return new Library();
  }

  /**
   * Returns the names of the runtime's standard global built-ins for editor tooling.
   * The immutable set does not include Context-specific installed globals or loaded module fields.
   *
   * @return standard global names, in unspecified order
   */
  public static Set<String> builtinNames() {
    var builtins = io.viki.elx.lib.Builtins.standard();
    Set<String> names = new LinkedHashSet<>();
    for (int i = 0; i < builtins.size(); i++) names.add(builtins.name(i));
    return Set.copyOf(names);
  }

  /**
   * Adds a named host callback, available as a global and for compile-time native declarations.
   * The function receives a borrowed Call containing explicit arguments without an inserted self.
   *
   * @param name nonempty global name not already present in this builder
   * @param function callback to invoke synchronously on the executing Context thread
   * @return this builder
   * @throws IllegalArgumentException if the name is empty or duplicated
   */
  public Library function(String name, HostFunction function) {
    return value(name, function);
  }

  /**
   * Adds a named Java value without recursively copying its object graph.
   * Null and VoidValue are valid bindings. A Library does not own runtime Pins or Java resources.
   *
   * @param name nonempty global name not already present in this builder
   * @param value Java value, possibly null; cannot be a Pin
   * @return this builder
   * @throws IllegalArgumentException if the name is empty, duplicated, or the value is a Pin
   */
  public Library value(String name, @Nullable Object value) {
    if (name.isEmpty() || definitions.containsKey(name)) {
      throw new IllegalArgumentException("Empty or duplicate library name: " + name);
    }
    if (value instanceof Pin) throw new IllegalArgumentException("Libraries cannot own Context-local Pins");
    definitions.put(name, value);
    return this;
  }
}

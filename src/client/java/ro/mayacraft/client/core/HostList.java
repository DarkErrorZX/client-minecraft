package ro.mayacraft.client.core;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Ce trebuie schimbat in lista Multiplayer ca sa arate serverele din host. Intrarile facute de jucator raman neatinse. */
public final class HostList {
    /** Nume si adresa, asa cum apar in lista. */
    public record Entry(String name, String ip) {}

    /** old == null inseamna adaugare; now == null inseamna stergere. */
    public record Op(Entry old, Entry now) {}

    /** managed: ce am adaugat noi, dupa ID-ul din panel. hidden: servere pe care jucatorul le-a sters din lista. */
    public record Plan(List<Op> ops, Map<String, Entry> managed, Set<String> hidden) {}

    private HostList() {}

    public static Plan plan(List<Entry> list, Map<String, Entry> managed, Map<String, Entry> wanted) {
        List<Op> ops = new ArrayList<>();
        Map<String, Entry> next = new LinkedHashMap<>();
        Set<String> hidden = new HashSet<>();
        Map<String, Entry> byIp = new LinkedHashMap<>();
        for (Entry e : list) byIp.putIfAbsent(e.ip(), e);
        Set<String> taken = new HashSet<>(byIp.keySet());
        managed.forEach((id, was) -> {
            Entry shown = byIp.get(was.ip());
            Entry want = wanted.get(id);
            if (want == null) {
                if (shown != null) {
                    ops.add(new Op(shown, null));
                    taken.remove(was.ip());
                }
            } else if (shown == null) {
                hidden.add(id);
            } else {
                // Numele schimbat de jucator ramane al lui.
                Entry now = new Entry(shown.name().equals(was.name()) ? want.name() : shown.name(), want.ip());
                if (!now.equals(shown)) ops.add(new Op(shown, now));
                taken.remove(was.ip());
                taken.add(want.ip());
                next.put(id, want);
            }
        });
        wanted.forEach((id, want) -> {
            if (!managed.containsKey(id) && taken.add(want.ip())) {
                ops.add(new Op(null, want));
                next.put(id, want);
            }
        });
        return new Plan(ops, next, hidden);
    }
}

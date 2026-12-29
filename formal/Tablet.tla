------------------------------- MODULE Tablet -------------------------------
EXTENDS Naturals, FiniteSets
CONSTANT Tasks
VARIABLES phase, linked, owner, approved, attempts, stopped, observed
vars == <<phase, linked, owner, approved, attempts, stopped, observed>>
Live == {"review", "open", "address", "body", "check", "commit"}
Work == Live \ {"review"}
Done == {"stopped", "expired", "blocked", "unknown", "prepared", "pressed", "reported"}
Init == /\ phase = [i \in Tasks |-> "new"]
        /\ linked = FALSE
        /\ owner = [i \in Tasks |-> 0]
        /\ approved = {}
        /\ attempts = [i \in Tasks |-> 0]
        /\ stopped = {}
        /\ observed = [i \in Tasks |-> "none"]
Free == \A i \in Tasks : phase[i] \notin Live
Pair == /\ Free /\ linked' = ~linked
        /\ UNCHANGED <<phase, owner, approved, attempts, stopped, observed>>
Move(i,s) == phase' = [phase EXCEPT ![i] = s]
Stable == UNCHANGED <<linked, owner, approved, attempts, stopped, observed>>
Offer(i) == /\ linked /\ Free /\ phase[i] = "new"
            /\ Move(i, "review")
            /\ owner' = [owner EXCEPT ![i] = 1]
            /\ UNCHANGED <<linked, approved, attempts, stopped, observed>>
Approve(i) == /\ linked /\ owner[i] = 1 /\ phase[i] = "review"
              /\ Move(i,"open")
              /\ approved' = approved \cup {i}
              /\ UNCHANGED <<linked, owner, attempts, stopped, observed>>
Step(i) == /\ phase[i] \in Work /\ i \in approved /\ linked /\ i \notin stopped
           /\ CASE phase[i] = "open" -> Move(i, "address") /\ Stable
                [] phase[i] = "address" -> (Move(i,"body") \/ Move(i,"check")) /\ Stable
                [] phase[i] = "body" -> Move(i,"check") /\ Stable
                [] phase[i] = "check" -> (Move(i,"commit") \/ Move(i,"prepared")) /\ Stable
                [] phase[i] = "commit" ->
                  /\ (Move(i,"pressed") \/ Move(i,"unknown"))
                  /\ attempts' = [attempts EXCEPT ![i] = @ + 1]
                  /\ UNCHANGED <<linked, owner, approved, stopped, observed>>
Lose(i) == /\ phase[i] \in Live
           /\ IF phase[i] = "review" THEN Move(i,"expired")
              ELSE (Move(i,"unknown") \/ Move(i,"blocked"))
           /\ Stable
Stop(i) == /\ phase[i] \in Live \cup {"new"}
           /\ Move(i,"stopped") /\ stopped' = stopped \cup {i}
           /\ UNCHANGED <<linked, owner, approved, attempts, observed>>
Report(i) == /\ phase[i] \in {"pressed", "prepared"} /\ Move(i,"reported") /\ Stable
Read(i) == /\ phase[i] \in Done
           /\ observed' = [observed EXCEPT ![i] = phase[i]]
           /\ UNCHANGED <<phase, owner, linked, approved, attempts, stopped>>
Advance(i) == Approve(i) \/ Step(i) \/ Lose(i)
Next == Pair \/ \E i \in Tasks : Offer(i) \/ Advance(i) \/ Stop(i) \/ Report(i) \/ Read(i)
Spec == Init /\ [][Next]_vars /\ (\A i \in Tasks : WF_vars(Advance(i)))
Safe == /\ Cardinality({i \in Tasks : phase[i] \in Live}) <= 1
        /\ \A i \in Tasks :
            /\ attempts[i] \in 0..1
            /\ (attempts[i] > 0 => i \in approved /\ owner[i] = 1)
            /\ (phase[i] \in Work => i \in approved /\ linked)
            /\ (i \in stopped => attempts[i] = 0 /\ phase[i] = "stopped")
            /\ (observed[i] = "pressed" => attempts[i] = 1)
            /\ (phase[i] = "unknown" => observed[i] \in {"none","unknown"})
Resolves == \A i \in Tasks : (phase[i] \in Live) ~> (phase[i] \in Done)
=============================================================================

----------------------------- MODULE TabletQr -----------------------------
EXTENDS Naturals
TabletLinkTransitions == {<<"absent", "pairing">>, <<"linked", "absent">>, <<"pairing", "linked">>}
(* One physical challenge, two successive reservations for it. One signed owner
   or practice manager may reserve, only a tablet holding the proof may accept
   the exact reservation it reviewed. A lost response uses the same target.
   Time advances once to expiry. The linked token is independent of expiry.
   Android leaves the scan screen on cancellation. Disconnect removes authority.
   Scheduling and the active grant are checked separately by the host. *)
VARIABLES link, reservation, seen, accepted, confirmed, live, proof, scope, manager, violation
vars == <<link,reservation,seen,accepted,confirmed,live,proof,scope,manager,violation>>
Init == /\ link = "absent" /\ reservation = 0 /\ seen = 0 /\ accepted = 0
        /\ confirmed = FALSE /\ live = TRUE /\ proof = TRUE
        /\ scope \in {"practice","account"} /\ manager \in BOOLEAN /\ violation = FALSE
Scan == /\ link # "linked" /\ live /\ reservation < 2 /\ (manager \/ scope = "account")
        /\ link' = "pairing" /\ reservation' = reservation + 1
        /\ UNCHANGED <<seen,accepted,confirmed,live,proof,scope,manager,violation>>
Review == /\ link = "pairing" /\ live /\ proof /\ seen = 0
          /\ seen' = reservation /\ UNCHANGED <<link,reservation,accepted,confirmed,live,proof,scope,manager,violation>>
Cancel == /\ accepted = 0 /\ proof /\ proof' = FALSE
          /\ UNCHANGED <<link,reservation,seen,accepted,confirmed,live,scope,manager,violation>>
Expire == /\ live /\ live' = FALSE
          /\ UNCHANGED <<link,reservation,seen,accepted,confirmed,proof,scope,manager,violation>>
Consent == /\ accepted = 0 /\ proof /\ seen # 0 /\ live /\ accepted' = seen
           /\ UNCHANGED <<link,reservation,seen,confirmed,live,proof,scope,manager,violation>>
Bind == /\ link = "pairing" /\ live /\ proof /\ accepted = reservation
        /\ link' = "linked"
        /\ violation' = (violation \/ ~proof \/ ~live \/ seen # reservation \/ accepted # reservation)
        /\ UNCHANGED <<reservation,seen,accepted,confirmed,live,proof,scope,manager>>
Readback == /\ link = "linked" /\ accepted = reservation /\ ~confirmed /\ confirmed' = TRUE
            /\ UNCHANGED <<link,reservation,seen,accepted,live,proof,scope,manager,violation>>
Unlink == /\ link = "linked" /\ link' = "absent" /\ confirmed' = FALSE
          /\ UNCHANGED <<reservation,seen,accepted,live,proof,scope,manager,violation>>
Next == Scan \/ Review \/ Cancel \/ Expire \/ Consent \/ Bind \/ Readback \/ Unlink
Spec == Init /\ [][Next]_vars /\ WF_vars(Readback) /\ WF_vars(Expire)
Safe == /\ ~violation /\ (confirmed => link = "linked")
        /\ (link = "linked" => proof /\ accepted = reservation /\ accepted # 0)
        /\ (scope = "practice" /\ ~manager => link = "absent")
Moves == [][link' = link \/ <<link,link'>> \in TabletLinkTransitions]_vars
Resolved == /\ (link = "linked" ~> (confirmed \/ link # "linked"))
            /\ ((link = "pairing" /\ live) ~> (link = "linked" \/ ~live))
==========================================================================

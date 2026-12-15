package app.lyra.kabinet.intake;

import app.lyra.kabinet.client.ClientService;
import app.lyra.kabinet.common.ApiException;
import app.lyra.kabinet.intake.IntakeDtos.*;
import app.lyra.kabinet.therapist.CurrentTherapist;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api")
@Transactional
public class IntakeController {
    private final IntakeRepository intakes;
    private final ConsentRepository consents;
    private final ClientService clients;
    private final CurrentTherapist current;

    public IntakeController(IntakeRepository intakes, ConsentRepository consents, ClientService clients, CurrentTherapist current) {
        this.intakes = intakes;
        this.consents = consents;
        this.clients = clients;
        this.current = current;
    }

    /** There is no intake yet — we return an empty one rather than a 404: for the frontend it is the same screen. */
    @GetMapping("/clients/{clientId}/intake")
    IntakeOut read(@PathVariable Long clientId) {
        clients.getOwned(current.id(), clientId);
        return intakes.findByClientId(clientId).map(IntakeOut::of).orElse(IntakeOut.empty(clientId));
    }

    @PutMapping("/clients/{clientId}/intake")
    IntakeOut upsert(@PathVariable Long clientId, @RequestBody IntakeIn in) {
        clients.getOwned(current.id(), clientId);
        var i = intakes.findByClientId(clientId).orElseGet(() -> {
            var n = new Intake();
            n.setTherapistId(current.id());
            n.setClientId(clientId);
            return n;
        });
        i.setRequest(in.v(in.request()));
        i.setExpectations(in.v(in.expectations()));
        i.setContext(in.v(in.context()));
        i.setRisks(in.v(in.risks()));
        i.setAttention(in.v(in.attention()));
        return IntakeOut.of(intakes.save(i));
    }

    @GetMapping("/clients/{clientId}/consents")
    List<ConsentOut> listConsents(@PathVariable Long clientId) {
        clients.getOwned(current.id(), clientId);
        return consents.findAllByClientIdOrderByGrantedAtDescIdDesc(clientId).stream().map(ConsentOut::of).toList();
    }

    /** A new consent of the same kind becomes a new row: the "granted → revoked → granted again" history is preserved. */
    @PostMapping("/clients/{clientId}/consents")
    @ResponseStatus(HttpStatus.CREATED)
    ConsentOut grant(@PathVariable Long clientId, @Valid @RequestBody ConsentIn in) {
        clients.getOwned(current.id(), clientId);
        var c = new Consent();
        c.setTherapistId(current.id());
        c.setClientId(clientId);
        c.setKind(in.kind());
        c.setNote(in.note() == null ? "" : in.note());
        return ConsentOut.of(consents.save(c));
    }

    @PostMapping("/consents/{id}/revoke")
    ConsentOut revoke(@PathVariable Long id) {
        var c = consents.findByIdAndTherapistId(id, current.id()).orElseThrow(() -> ApiException.notFound("consent"));
        if (c.getRevokedAt() == null) c.setRevokedAt(Instant.now());
        return ConsentOut.of(consents.save(c));
    }
}

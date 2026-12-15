package app.lyra.kabinet.measure;

import app.lyra.kabinet.client.Client;
import app.lyra.kabinet.client.ClientRepository;
import app.lyra.kabinet.common.Json;
import app.lyra.kabinet.measure.MeasureDtos.MeasureOut;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;

@Service
public class MeasureService {
    private final MeasureRepository repo;
    private final ClientRepository clients;
    private final Json json;

    public MeasureService(MeasureRepository repo, ClientRepository clients, Json json) {
        this.repo = repo;
        this.clients = clients;
        this.json = json;
    }

    public MeasureOut out(Measure m) {
        return new MeasureOut(m.getId(), m.getClientId(), m.getInstrument(), json.read(m.getAnswers(), Json.INTS, null),
                m.getScore(), m.getBand(), m.isRiskFlag(), m.getFilledBy(), m.getRequestedAt(), m.getFilledAt());
    }

    /** Computes the score and the band; when the risk flag is set it raises the client's risk level to high. */
    public Measure fill(Measure m, List<Integer> answers, String by) {
        var inst = Instruments.get(m.getInstrument());
        var scored = Instruments.score(inst, answers);
        m.setAnswers(json.write(answers));
        m.setScore(scored.score());
        m.setBand(scored.band());
        m.setRiskFlag(scored.risk());
        m.setFilledBy(by);
        m.setFilledAt(Instant.now());
        if (scored.risk()) {
            clients.findById(m.getClientId()).ifPresent(c -> {
                if (!"high".equals(c.getRiskLevel())) { c.setRiskLevel("high"); clients.save(c); }
            });
        }
        return repo.save(m);
    }

    public Measure request(Long therapistId, Client client, String instrument) {
        Instruments.get(instrument);
        var m = new Measure();
        m.setTherapistId(therapistId);
        m.setClientId(client.getId());
        m.setInstrument(instrument);
        return repo.save(m);
    }
}

package com.cloud.hub.web.arpu;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.Test;

import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ArpuLookupServiceTest {

    private final ArpuLookupService service = new ArpuLookupService(
            new ObjectMapper(),
            "https://ysmapp.bj.10086.cn/",
            "app_share",
            "HB01006",
            Runnable::run
    );

    @Test
    public void buildsDirectOfficialRequestUrl() {
        String url = service.requestUrl("13800138000");
        assertEquals(
                "https://ysmapp.bj.10086.cn/app/channel-web/busiCore/customerValidateAndConsumption.action"
                        + "?submitPhoneNO=13800138000&submitChannel=app_share&submitCode=HB01006",
                url
        );
    }

    @Test
    public void normalizesOfficialEntityAndIntegratesWithCalculator() {
        Map<String, Object> entity = new LinkedHashMap<>();
        entity.put("arpu_1", 90.0);
        entity.put("arpu_2", 80.0);
        entity.put("arpu_3", 70.0);
        entity.put("arpu_4", 60.0);
        entity.put("arpu_5", 50.0);
        entity.put("arpu_6", 40.0);
        entity.put("arpu_avg6", 65.0);

        Map<String, Object> normalized = service.normalizeArpuData(entity, YearMonth.of(2026, 12));
        List<?> monthly = (List<?>) normalized.get("arpu");
        assertEquals(7, monthly.size());
        assertEquals("2026-12", ((Map<?, ?>) monthly.get(0)).get("month"));
        assertEquals("2026-11", ((Map<?, ?>) monthly.get(1)).get("month"));
        assertEquals(65.0, normalized.get("avg_6"));

        ArpuAverageCalculator.Result avg = ArpuAverageCalculator.calculate(monthly);
        assertEquals(80.0, avg.getAverage3(), 0.001);
        assertEquals(65.0, avg.getAverage6(), 0.001);
        assertEquals(3, avg.getAvailable3());
        assertEquals(6, avg.getAvailable6());
    }

    @Test
    public void loadsBundledActivitiesConfig() throws Exception {
        Map<String, Object> data = service.loadActivities();
        List<?> items = (List<?>) data.get("items");
        assertFalse(items.isEmpty());
        assertTrue(items.size() >= 50);
    }
}

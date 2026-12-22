package com.cloud.hub.web.arpu;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.javamail.JavaMailSender;

import java.io.File;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ArpuEligibilityPollServiceTest {

    @Rule
    public TemporaryFolder temp = new TemporaryFolder();

    @Test
    public void seedsDefaultPhoneAndSupportsUpsertAndRemove() throws Exception {
        File dataFile = new File(temp.getRoot(), "arpu-poll.json");
        ArpuLookupService lookup = new ArpuLookupService(
                new ObjectMapper(),
                "https://ysmapp.bj.10086.cn",
                "app_share",
                "HB01006",
                Runnable::run
        );
        ArpuEligibilityPollService poll = new ArpuEligibilityPollService(
                lookup,
                new ObjectMapper(),
                emptyProvider(),
                true,
                "",
                "",
                dataFile.getAbsolutePath(),
                "15340148704"
        );

        List<ArpuEligibilityPollService.PollTask> initial = poll.list();
        assertEquals(1, initial.size());
        assertEquals("15340148704", initial.get(0).getPhoneNo());
        assertEquals("double_flow", initial.get(0).getBizKey());
        assertTrue(initial.get(0).isActive());

        poll.upsert("13800138000", "anxin", "test@qq.com");
        assertEquals(2, poll.list().size());

        assertTrue(poll.remove("13800138000", "anxin"));
        assertFalse(poll.remove("13800138000", "anxin"));
        assertEquals(1, poll.list().size());
    }

    private ObjectProvider<JavaMailSender> emptyProvider() {
        return new ObjectProvider<JavaMailSender>() {
            @Override public JavaMailSender getObject(Object... args) throws BeansException { return null; }
            @Override public JavaMailSender getIfAvailable() throws BeansException { return null; }
            @Override public JavaMailSender getIfUnique() throws BeansException { return null; }
            @Override public JavaMailSender getObject() throws BeansException { return null; }
        };
    }
}

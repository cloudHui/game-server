package com.cloud.hub.web.controller;

import com.cloud.hub.common.annotation.Log;
import com.cloud.hub.common.annotation.RequiresAdmin;
import com.cloud.hub.common.core.domain.AjaxResult;
import com.cloud.hub.common.enums.BusinessType;
import com.cloud.hub.web.arpu.ArpuAverageCalculator;
import com.cloud.hub.web.arpu.ArpuEligibilityPollService;
import com.cloud.hub.web.arpu.ArpuLookupService;
import com.cloud.hub.web.dto.ArpuCheckDto;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.validation.Valid;
import java.io.IOException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 * 管理员 ARPU、北京移动权益查询与活动轮询控制器。
 *
 * @author cloud
 */
@RestController
@RequestMapping("/api/admin/arpu")
@RequiresAdmin
public class ArpuAdminController {

    private final ArpuLookupService lookup;
    private final ArpuEligibilityPollService pollService;

    public ArpuAdminController(ArpuLookupService lookup, ArpuEligibilityPollService pollService) {
        this.lookup = lookup;
        this.pollService = pollService;
    }

    @PostMapping("/check")
    @Log(title = "ARPU查询", businessType = BusinessType.QUERY)
    public CompletableFuture<AjaxResult> check(@RequestBody @Valid ArpuCheckDto body) {
        String phoneNo = body.getPhoneNo();
        return lookup.checkAsync(phoneNo)
                .thenApply(data -> success(phoneNo, data))
                .exceptionally(failure -> AjaxResult.error(502, "ARPU 查询失败：" + cause(failure)));
    }

    @PostMapping("/eligibility")
    @Log(title = "移动活动资格查询", businessType = BusinessType.QUERY)
    public CompletableFuture<AjaxResult> eligibility(@RequestBody @Valid ArpuCheckDto body) {
        String phoneNo = body.getPhoneNo();
        String bizKey = body.getBizKey() == null ? "double_flow" : body.getBizKey().trim();
        return lookup.checkEligibilityAsync(phoneNo, bizKey)
                .thenApply(data -> {
                    AjaxResult result = AjaxResult.success();
                    result.put("phoneNo", phoneNo);
                    result.put("data", data);
                    return result;
                })
                .exceptionally(failure -> AjaxResult.error(502, "资格查询失败：" + cause(failure)));
    }

    @GetMapping("/activities")
    public AjaxResult activities() {
        try {
            AjaxResult result = AjaxResult.success();
            result.put("data", lookup.loadActivities());
            return result;
        } catch (IOException e) {
            return AjaxResult.error(500, "加载业务大全失败：" + e.getMessage());
        }
    }

    @GetMapping("/poll")
    public AjaxResult listPolls() {
        AjaxResult result = AjaxResult.success();
        result.put("tasks", pollService.list());
        result.put("mailConfigured", pollService.isMailConfigured(""));
        return result;
    }

    @PostMapping("/poll")
    @Log(title = "添加活动轮询", businessType = BusinessType.INSERT)
    public AjaxResult addPoll(@RequestBody @Valid ArpuCheckDto body) {
        try {
            ArpuEligibilityPollService.PollTask task = pollService.upsert(body.getPhoneNo(), body.getBizKey(), body.getEmail());
            AjaxResult result = AjaxResult.success("已加入自动轮询");
            result.put("task", task);
            return result;
        } catch (IllegalArgumentException e) {
            return AjaxResult.error(400, e.getMessage());
        }
    }

    @PostMapping("/poll/delete")
    @Log(title = "删除活动轮询", businessType = BusinessType.DELETE)
    public AjaxResult removePoll(@RequestBody @Valid ArpuCheckDto body) {
        boolean removed = pollService.remove(body.getPhoneNo(), body.getBizKey());
        return removed ? AjaxResult.success("已删除轮询任务") : AjaxResult.error(404, "未找到该轮询任务");
    }

    @PostMapping("/poll/run")
    @Log(title = "立即执行活动轮询", businessType = BusinessType.OTHER)
    public AjaxResult runPollNow() {
        AjaxResult result = AjaxResult.success("轮询检测完成");
        result.put("summary", pollService.runNow());
        return result;
    }

    private String cause(Throwable error) {
        Throwable current = error;
        while (current instanceof CompletionException && current.getCause() != null) {
            current = current.getCause();
        }
        return current.getMessage() == null ? "上游无错误信息" : current.getMessage();
    }

    private AjaxResult success(String phoneNo, Map<String, Object> data) {
        Object monthly = data.get("arpu");
        List<?> values = monthly instanceof List ? (List<?>) monthly : Collections.emptyList();
        ArpuAverageCalculator.Result averages = ArpuAverageCalculator.calculate(values);

        AjaxResult result = AjaxResult.success();
        result.put("phoneNo", phoneNo);
        result.put("requestUrl", lookup.requestUrl(phoneNo));
        result.put("data", data);
        result.put("calculated", averageMap(averages));
        return result;
    }

    private Map<String, Object> averageMap(ArpuAverageCalculator.Result averages) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("average3", averages.getAverage3());
        result.put("available3", averages.getAvailable3());
        result.put("average6", averages.getAverage6());
        result.put("available6", averages.getAvailable6());
        return result;
    }
}

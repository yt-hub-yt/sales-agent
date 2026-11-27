package com.jichi.salesAgent.service;

import com.jichi.salesAgent.dto.MonthlyTrendDTO;
import com.jichi.salesAgent.dto.ProductSalesDTO;
import com.jichi.salesAgent.dto.RegionSalesDTO;
import com.jichi.salesAgent.dto.RepSalesDTO;
import com.jichi.salesAgent.entity.Product;
import com.jichi.salesAgent.entity.SalesOrder;
import com.jichi.salesAgent.entity.SalesRegion;
import com.jichi.salesAgent.entity.SalesRep;
import com.jichi.salesAgent.repository.ProductRepository;
import com.jichi.salesAgent.repository.SalesOrderRepository;
import com.jichi.salesAgent.repository.SalesRegionRepository;
import com.jichi.salesAgent.repository.SalesRepRepository;
import com.jichi.salesAgent.security.UserContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cglib.core.Local;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class SalesQueryService {
    private final SalesOrderRepository orderRepository;
    private final SalesRepRepository repRepository;
    private final ProductRepository productRepository;
    private final SalesRegionRepository regionRepository;


    // ============================================================
    // 基础查询
    // ============================================================

    /**
     *查询指定时间的订单列表
     * 权限过滤由调用方（工具层）传入 regionId / repId 参数决定
     */
    public List<SalesOrder> queryOrders(Long repId, Long regionId, LocalDate start, LocalDate end){

        UserContext.UserInfo currentUser = UserContext.get();

        if(currentUser != null){
            if("SALES_REP".equals(currentUser.role())){
                // 普通销售员只能查自己的订单
                repId = currentUser.repId();
            }else if("SALES_MANAGER".equals(currentUser.role())){
                // 主管只能查本大区（若传入的 regionId 不是自己管辖的大区，强制覆盖）
                if(regionId == null || !regionId.equals(currentUser.regionId())){
                    regionId = currentUser.regionId();
                }
            }
            // SALES_DIRECTOR： 不限制，查询范围由传入参数决定
        }

        // 后续查询逻辑不变： repId 、 regionId 已经被正确设置
        // return doQueryOrders(repId, regionId, start, end);


        if(repId != null){
        return orderRepository.findByRepIdAndOrderDateBetween(repId, start, end);
    }
    if(regionId != null){
        return orderRepository.findByRegionIdAndOrderDateBetween(regionId, start, end);
    }
    // 全量查询（只有SALES_DIRECTOR 销售经理）角色会走到这里
        return orderRepository.findAll().stream()
                .filter(o -> !o.getOrderDate().isBefore(start) && !o.getOrderDate().isAfter(end))
                .collect(Collectors.toList());
    }

    /**
     * 查询总销售额
     */
    public BigDecimal queryTotalAmount(Long regionId, LocalDate start, LocalDate end){
        if(regionId != null){
            return orderRepository.sumAmoutByRegion(regionId, start, end);
        }
        return orderRepository.findAll().stream()
                .filter(o -> o.getStatus().equals("COMPLETED"))
                .filter(o -> !o.getOrderDate().isBefore(start) && !o.getOrderDate().isAfter(end))
                .map(SalesOrder::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    // ============================================================
    // 排名查询
    // ============================================================

    /**
     * 销售员业绩排名（带姓名，大区信息）
     */
    // 排名数据缓存 5 分钟
    @Cacheable(value = "rep-ranking",
               key = "#start.toString() + '_' + #end.toString() + '_' + #topN")
    public List<RepSalesDTO> queryRepRanking(LocalDate start, LocalDate end, int topN){
        List<Object[]> raw = orderRepository.findRepRanking(start, end);

        // 批量查询销售员信息 避免 N+1
        Map<Long, SalesRep> repMap = repRepository.findAll().stream()
                .collect(Collectors.toMap(SalesRep::getId, r -> r));

        Map<Long, String> regionNameMap = regionRepository.findAll().stream()
                .collect(Collectors.toMap(r -> r.getId(),
                        r -> r.getName()));
        List<RepSalesDTO> result = new ArrayList<>();
        for (Object[] row : raw) {
            Long repId = ((Number) row[0]).longValue();
            BigDecimal total = new BigDecimal(row[1].toString());
            SalesRep rep = repMap.get(repId);
            if(rep == null) continue;

            String regionName = regionNameMap.getOrDefault(rep.getRegionId(), "未知");
            // 这里 orderCount 需要单独查，简化处理用 0
            result.add(new RepSalesDTO(repId, rep.getName(), rep.getRegionId(), regionName, total, 0));

            if(result.size() >= topN) break;
        }
        return result;
    }

    /**
     * 大区业绩排名
     */
    @Cacheable(value = "region-ranking",
              key = "#start.toString() + '_' + #end.toString()")
    public List<RegionSalesDTO> queryRegionRanking(LocalDate start, LocalDate end){
        List<Object[]> raw = orderRepository.findRegionRanking(start, end);

        // 批量查询大区信息
        Map<Long, String> regionNameMap = regionRepository.findAll().stream()
                .collect(Collectors.toMap(r -> r.getId(),
                        r -> r.getName()));
        return raw.stream().map(row -> {
            Long regionId = ((Number) row[0]).longValue();
            BigDecimal total = new BigDecimal(row[1].toString());
            String regionName = regionNameMap.getOrDefault(regionId, "未知");
            return new RegionSalesDTO(regionId, regionName, total, 0, BigDecimal.ZERO);
        }).collect(Collectors.toList());
    }

    /**
     * 产品销售排名
     */
    public List<ProductSalesDTO> queryProductRanking(LocalDate start, LocalDate end, int topN){
        List<Object[]> raw = orderRepository.findProductRanking(start, end);

        Map<Long, Product> productMap = productRepository.findAll().stream()
                .collect(Collectors.toMap(p -> p.getId(), p -> p));
        List<ProductSalesDTO> result = new ArrayList<>();
        for (Object[] row : raw) {
            Long productId = ((Number) row[0]).longValue();
            BigDecimal total = new BigDecimal(row[1].toString());
            Integer qty = ((Number) row[2]).intValue();
            Product product = productMap.get(productId);
            if(product == null) continue;
            result.add(new ProductSalesDTO(productId, product.getSkuCode(), product.getName(), product.getCategory(),
                    total, qty));
            if(result.size() >= topN) break;
        }
        return result;
    }

    // ============================================================
    // 趋势分析
    // ============================================================

    /**
     * 月度趋势数据（近 N 个月）
     */
    @Cacheable(value = "monthly-trend",
              key = "(#regionId == null ? 'all' : #regionId.toString() + '_' + #months)")
    public List<MonthlyTrendDTO> queryMonthlyTrend(Long regionId, int months){
        LocalDate end = LocalDate.now();
        LocalDate start = end.minusMonths(months).withDayOfMonth(1);

        List<Object[]> raw = orderRepository.findMonthlyTrend(regionId, start, end);
        return raw.stream().map(row -> new MonthlyTrendDTO(row[0].toString(),
                new BigDecimal(row[1].toString()), ((Number) row[2]).intValue()))
                .collect(Collectors.toList());
    }

    /**
     * 计算环比增长率 当前 VS 上期
     */
    public BigDecimal calcGrowthRate(BigDecimal current, BigDecimal previous){
        if(previous == null || previous.compareTo(BigDecimal.ZERO) == 0){
            return null;  // 上期为零，无法计算
        }
        return current.subtract(previous)
                .divide(previous, 4, RoundingMode.HALF_UP)
                .multiply(BigDecimal.valueOf(100))
                .setScale(2, RoundingMode.HALF_UP);
    }


    // ============================================================
    // 异常检测辅助
    // ============================================================

    /**
     * 查询产品最后一次出单日期
     */
    public LocalDate queryLastOrderDate(Long productId){
        return orderRepository.findLastOrderDateByProduct(productId);
    }

    /**
     * 查询大区在指定时段内的订单数
     */
    public Long queryOrderCount(Long regionId, LocalDate start, LocalDate end){
       return orderRepository.countCompletedByRegion(regionId, start, end);
    }

    /**
     * 查询所有销售员退单率
     */
    public List<Object[]> queryRefundRates(LocalDate start, LocalDate end){
        return orderRepository.findRefundRateByRep(start, end);
    }

    // ============================================================
    // 辅助查询（名称解析）
    // ============================================================

    public String getRepName(Long repId){
        return repRepository.findById(repId)
                .map(SalesRep::getName)
                .orElse("位置销售员");
    }

    public String getRegionName(Long regionId){
        return regionRepository.findById(regionId)
                .map(SalesRegion::getName)
                .orElse("未知大区");
    }

    @Cacheable(value = "region-meta", key = "#regionName")
    public Long getRegionIdByName(String regionName){
        return regionRepository.findByName(regionName)
                .map(SalesRegion::getId)
                .orElse(null);
    }

    public Long getRepIdByName(String repName){
       return repRepository.findByName(repName)
               .map(r -> r.getId())
               .orElse(null);
    }


}

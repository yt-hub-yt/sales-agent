package com.jichi.salesAgent.repository;

import com.jichi.salesAgent.entity.SalesOrder;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Repository
public interface SalesOrderRepository extends JpaRepository<SalesOrder, Long> {

    // 按销售员查
    List<SalesOrder> findByRepIdAndOrderDateBetween(Long repId, LocalDate start, LocalDate end);

    // 按大区查
    List<SalesOrder> findByRegionIdAndOrderDateBetween(Long regionId, LocalDate start, LocalDate end);

    // 按产品查
    List<SalesOrder> findByProductIdAndOrderDateBetween(Long productId, LocalDate start, LocalDate end);

    // 某大区某时段的完成订单总金额
    @Query("select coalesce(sum(o.amount), 0) from SalesOrder o " +
            "where o.regionId = :regionId and o.status = 'COMPLETED' " +
            "and o.orderDate between :start and :end" )
    BigDecimal sumAmoutByRegion(@Param("region") Long regionId,
                                @Param("start") LocalDate start,
                                @Param("end") LocalDate end);

    // 某销售员某时段的完成订单总金额
    @Query("select coalesce(sum(o.amount), 0) from SalesOrder o " +
           "where o.repId = :repId and o.status = 'COMPLETED' " +
           "and o.orderDate between :start and :end ")
    BigDecimal sumAmoutByRep(@Param("repId") Long repId,
                             @Param("start") LocalDate start,
                             @Param("end") LocalDate end);

    // 各销售员的业绩排名
    @Query("select o.repId, sum(o.amount) total from SalesOrder o " +
           "where o.status = 'COMPLETED' and o.orderDate between :start and :end " +
           "group by o.repId order by total desc")
    List<Object[]> findRepRanking(@Param("start") LocalDate start,
                                  @Param("end") LocalDate end);

    // 各大区业绩排名
    @Query("select o.regionId, sum(o.amount) total from SalesOrder o " +
           "where o.status = 'COMPLETED' and o.orderDate between :start and :end " +
           "group by o.regionId order by total desc")
    List<Object[]> findRegionRanking(@Param("start") LocalDate start,
                                     @Param("end") LocalDate end);

    // 各产品销售排名
    @Query("SELECT o.productId, SUM(o.amount) AS total, SUM(o.quantity) AS qty " +
            "FROM SalesOrder o WHERE o.status = 'COMPLETED' " +
            "AND o.orderDate BETWEEN :start AND :end " +
            "GROUP BY o.productId ORDER BY total DESC")
    List<Object[]> findProductRanking(@Param("start") LocalDate start,
                                      @Param("end") LocalDate end);

    // 月度汇总（用于趋势分析）
    @Query(value = "SELECT DATE_FORMAT(order_date, '%Y-%m') AS month, " +
            "SUM(amount) AS total, COUNT(*) AS order_count " +
            "FROM sa_sales_order WHERE status = 'COMPLETED' " +
            "AND (:regionId IS NULL OR region_id = :regionId) " +
            "AND order_date BETWEEN :start AND :end " +
            "GROUP BY month ORDER BY month",
            nativeQuery = true)
    List<Object[]> findMonthlyTrend(@Param("regionId") Long regionId,
                                    @Param("start") LocalDate start,
                                    @Param("end") LocalDate end);

    // 产品最近一次出单日期（用于预警）
    @Query("SELECT MAX(o.orderDate) FROM SalesOrder o " +
            "WHERE o.productId = :productId AND o.status = 'COMPLETED'")
    LocalDate findLastOrderDateByProduct(@Param("productId") Long productId);

    // 某销售员的退单率统计
    @Query("SELECT o.repId, " +
            "SUM(CASE WHEN o.status = 'REFUNDED' THEN 1 ELSE 0 END) AS refunded, " +
            "COUNT(*) AS total " +
            "FROM SalesOrder o WHERE o.orderDate BETWEEN :start AND :end " +
            "GROUP BY o.repId")
    List<Object[]> findRefundRateByRep(@Param("start") LocalDate start,
                                       @Param("end") LocalDate end);

    // 某大区某时段的订单数（用于异常检测）
    @Query("SELECT COUNT(o) FROM SalesOrder o " +
            "WHERE o.regionId = :regionId AND o.status = 'COMPLETED' " +
            "AND o.orderDate BETWEEN :start AND :end")
    Long countCompletedByRegion(@Param("regionId") Long regionId,
                                @Param("start") LocalDate start,
                                @Param("end") LocalDate end);
}

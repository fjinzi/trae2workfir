package com.seckill.controller;

import com.seckill.entity.SeckillOrder;
import com.seckill.entity.SeckillProduct;
import com.seckill.mapper.SeckillOrderMapper;
import com.seckill.mapper.SeckillProductMapper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/seckill")
public class SeckillController {

    @Autowired
    private SeckillProductMapper productMapper;

    @Autowired
    private SeckillOrderMapper orderMapper;

    @PostMapping("/execute/{productId}")
    public ResponseEntity<Map<String, Object>> seckill(@PathVariable String productId, HttpServletRequest request) {
        Map<String, Object> result = new HashMap<>();
        Long userId = (Long) request.getAttribute("userId");

        if (userId == null) {
            result.put("success", false);
            result.put("message", "请先登录后再进行秒杀");
            return ResponseEntity.ok(result);
        }

        try {
            SeckillProduct product = productMapper.selectById(Long.valueOf(productId));
            if (product == null) {
                log.warn("商品不存在，productId: {}", productId);
                result.put("success", false);
                result.put("message", "商品不存在");
                return ResponseEntity.ok(result);
            }

            if (product.getStock() <= 0) {
                log.info("库存不足，productId: {}, stock: {}", productId, product.getStock());
                result.put("success", false);
                result.put("message", "库存不足");
                return ResponseEntity.ok(result);
            }

            SeckillOrder existingOrder = orderMapper.selectOne(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<SeckillOrder>()
                    .eq(SeckillOrder::getUserId, userId)
                    .eq(SeckillOrder::getProductId, Long.valueOf(productId))
            );

            if (existingOrder != null) {
                log.info("用户已购买过该商品，productId: {}, userId: {}", productId, userId);
                result.put("success", false);
                result.put("message", "您已购买过该商品");
                return ResponseEntity.ok(result);
            }

            synchronized (this) {
                product = productMapper.selectById(Long.valueOf(productId));
                if (product.getStock() <= 0) {
                    result.put("success", false);
                    result.put("message", "库存不足");
                    return ResponseEntity.ok(result);
                }

                product.setStock(product.getStock() - 1);
                int updated = productMapper.updateById(product);
                
                if (updated > 0) {
                    SeckillOrder order = new SeckillOrder();
                    order.setUserId(userId);
                    order.setProductId(Long.valueOf(productId));
                    order.setCreateTime(LocalDateTime.now());
                    order.setStatus(1);
                    orderMapper.insert(order);

                    log.info("秒杀成功，productId: {}, userId: {}, remainingStock: {}", productId, userId, product.getStock());
                    result.put("success", true);
                    result.put("message", "抢购成功！");
                    result.put("stock", product.getStock());
                    return ResponseEntity.ok(result);
                } else {
                    log.warn("库存扣减失败，productId: {}", productId);
                    result.put("success", false);
                    result.put("message", "系统繁忙，请稍后重试");
                    return ResponseEntity.ok(result);
                }
            }

        } catch (Exception e) {
            log.error("秒杀异常，productId: {}, userId: {}", productId, userId, e);
            result.put("success", false);
            result.put("message", "系统错误：" + e.getMessage());
            return ResponseEntity.internalServerError().body(result);
        }
    }

    @GetMapping("/products")
    public ResponseEntity<Map<String, Object>> getProducts() {
        Map<String, Object> result = new HashMap<>();
        try {
            LocalDateTime now = LocalDateTime.now();
            List<SeckillProduct> products = productMapper.selectList(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<SeckillProduct>()
                    .eq(SeckillProduct::getStatus, 1)
                    .le(SeckillProduct::getStartTime, now)
                    .ge(SeckillProduct::getEndTime, now)
                    .gt(SeckillProduct::getStock, 0)
            );
            
            result.put("success", true);
            result.put("data", products);
            return ResponseEntity.ok(result);
        } catch (Exception e) {
            log.error("查询商品列表失败", e);
            result.put("success", false);
            result.put("message", "查询失败：" + e.getMessage());
            return ResponseEntity.internalServerError().body(result);
        }
    }

    @PostMapping("/init/{productId}")
    public ResponseEntity<Map<String, Object>> initProduct(
            @PathVariable String productId,
            @RequestParam(defaultValue = "1000") Integer stock,
            @RequestParam(defaultValue = "iPhone 15 Pro") String name,
            @RequestParam(defaultValue = "5999") Double price) {
        
        Map<String, Object> result = new HashMap<>();
        
        try {
            SeckillProduct product = productMapper.selectById(Long.valueOf(productId));
            
            if (product != null) {
                product.setStock(stock);
                productMapper.updateById(product);
            } else {
                product = new SeckillProduct();
                product.setId(Long.valueOf(productId));
                product.setName(name);
                product.setPrice(BigDecimal.valueOf(price));
                product.setStock(stock);
                product.setStatus(1);
                product.setStartTime(LocalDateTime.now());
                product.setEndTime(LocalDateTime.now().plusHours(24));
                productMapper.insert(product);
            }

            log.info("商品初始化成功，productId: {}, stock: {}", productId, stock);
            
            result.put("success", true);
            result.put("message", "商品初始化成功");
            result.put("data", product);
            return ResponseEntity.ok(result);
            
        } catch (Exception e) {
            log.error("商品初始化失败，productId: {}", productId, e);
            result.put("success", false);
            result.put("message", "初始化失败：" + e.getMessage());
            return ResponseEntity.internalServerError().body(result);
        }
    }
}

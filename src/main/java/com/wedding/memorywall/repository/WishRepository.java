package com.wedding.memorywall.repository;

import com.wedding.memorywall.entity.Wish;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface WishRepository extends JpaRepository<Wish, Long> {

    List<Wish> findAllByOrderByCreatedAtDesc();
}
